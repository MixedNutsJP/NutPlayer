# 07. オーディオ DSP

EQ / Filter / VEFX の信号処理の設計。
方式の選択理由は [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)、
構成の選択理由は [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)。
クラス設計とスレッド境界は [03. 詳細設計 §5.6](03-detailed-design.md)。

本書を独立させているのは、`03` が既に 758 行あり、数式を入れると
「クラス設計の文書」でなくなるため。

> **IIDX の内部仕様は非公開。** 本実装は種類と構成を借りた**近似**であり、
> 実機の音を再現したものではない。特に GARGLE は名称からの推定に基づく（§7.5）。

---

## 1. 信号連鎖

```
入力 PCM
  → VEFX（1種類だけ）        CHORUS / FLANGER / DISTORTION / COMPRESSOR / GARGLE
  → EQ（4バンド）             Low / Low-Mid / Hi-Mid / Hi
  → Filter                   LPF ←→ バイパス ←→ HPF
  → プリアンプ × PlayVolume   1回の乗算・20 ms ランプ
  → ハードクランプ
出力 PCM（入力と同じ形式）
```

### この順序を選んだ理由

| 判断 | 理由 |
|---|---|
| **非線形段（DISTORTION / GARGLE）を最上流に置く** | 逆順（EQ → DISTORTION）にすると、EQ のつまみを動かすたびに歪みの「量」まで変わり、**EQ が音量つまみのように振る舞う**。上流に置けば EQ と Filter が一貫して「後段の整形」として働き、歪みの耳障りな帯域を EQ で削れる |
| **COMPRESSOR も EQ の前に置く** | EQ の後だと、低音を +6 dB 上げた瞬間にコンプがそれに反応して**全体が沈む**（ポンピング）。「均してから整える」順にする |
| **Filter を EQ の後に置く** | Filter は演奏中に動かすもの、EQ は一度決めて放置するもの。Filter が下流にあれば EQ で作った音全体に均一に掛かる。逆順だと Filter を絞ったとき Hi-EQ が何をしても効かず、**UI 上の因果が壊れる** |
| **音量関係を最後に1回でまとめる** | プリアンプと PlayVolume を1つのスカラに畳んで乗算1回。クリップ判定の場所も1か所に確定する |

### `OFF` と `EQ ONLY` の違い

| 選択 | VEFX | EQ | Filter | PlayVolume |
|---|---|---|---|---|
| `OFF` | バイパス | **バイパス** | **バイパス** | 有効 |
| `EQ ONLY` | バイパス | 有効 | 有効 | 有効 |

`OFF` を「全部素通し」と定義することで、**加工前の音との A/B 比較スイッチ**になる。
EQ の効きを耳で確かめる手段は音楽プレーヤーに必要なので、これは実装都合ではなく機能。

---

## 2. 数値表現

| 決定 | 内容 | 理由 |
|---|---|---|
| 基底クラス | `androidx.media3.common.audio.BaseAudioProcessor` を継承 | 出力バッファの再利用（`replaceOutputBuffer`）・`isEnded`・`flush` の状態管理を肩代わりしてくれる |
| 受け付ける入力 | `ENCODING_PCM_16BIT` と `ENCODING_PCM_FLOAT` | 既定設定では 16bit が来る想定だが、**チェーン内での順序は media3 の実装依存なので実機で確認する**。将来 float 出力を有効にしたときに**1行も変えずに済む**よう float も受ける |
| 出力形式 | **入力と同一**（レート・チャンネル・エンコーディングを変えない） | 後続の Sonic / AudioTrack に影響を与えない |
| サンプル | `Float` | |
| **biquad の係数と状態** | **`Double`** | 96 kHz で 100 Hz のシェルフを組むと極が z=1 に極めて近く、float の直接形では量子化ノイズが可聴域に出る。ARM64 では実行コストが実質同じ |
| 差分方程式 | **転置直接形 II（DF2T）** | 浮動小数点では丸め誤差の蓄積が直接形 I より小さい。状態が2語で済む |
| float 出力 | **今回は有効化しない** | 多くの端末の AudioTrack は結局 16bit にリサンプルする。境界の丸めより「有効化して端末差の挙動を抱える」方がリスクが大きい。処理器側は float を受けられるので、後日1行で切り替えられる |

### `isActive()` は常に `true`

**重要。** media3 は `configure()` の直後に `isActive()` を評価し、
false なら**そのストリームの間ずっと処理器を外す**。
false にすると**再生中にユーザーが EQ を有効にしても効かない**。

バイパスは内部の高速パス（入力→出力のコピー）で表現する。
1バッファ数 KB の memcpy は無視できる。

**実装前に実機で確かめること**: 96/24 の曲を再生したとき、
`onConfigure` に渡ってくる `AudioFormat.encoding` が何になるか。
ここが `ENCODING_PCM_24BIT` などで来る場合、素通し（§下記）になってエフェクトが
ハイレゾ曲だけ効かなくなる。その場合は `setEnableFloatOutput` の有効化を検討する。

### 非対応形式では `AudioFormat.NOT_SET` を返す

`BaseAudioProcessor.isActive()` は `outputAudioFormat != NOT_SET` で判定されるため、
これで安全に無効化できる。

`UnhandledAudioFormatException` を投げると**再生自体が失敗する**。
想定外の音源で音が出なくなるより、エフェクトが黙って無効になる方がよい。

---

## 3. 双二次フィルタ

係数は [RBJ Audio EQ Cookbook](https://www.w3.org/TR/audio-eq-cookbook/) に準拠する。

### 共通の中間量

```
A       = 10^(gainDb / 40)                                  … peaking / shelving のみ
w0      = 2π · f0 / fs
cos_w0  = cos(w0),   sin_w0 = sin(w0)
α_Q     = sin_w0 / (2Q)                                     … peaking / LPF / HPF
α_S     = (sin_w0 / 2) · √( (A + 1/A)·(1/S − 1) + 2 )       … shelving
```

### Peaking EQ

```
b0 = 1 + α_Q·A      b1 = −2·cos_w0      b2 = 1 − α_Q·A
a0 = 1 + α_Q/A      a1 = −2·cos_w0      a2 = 1 − α_Q/A
```

### Low shelf

```
b0 =    A·( (A+1) − (A−1)·cos_w0 + 2·√A·α_S )
b1 =  2A·( (A−1) − (A+1)·cos_w0 )
b2 =    A·( (A+1) − (A−1)·cos_w0 − 2·√A·α_S )
a0 =        (A+1) + (A−1)·cos_w0 + 2·√A·α_S
a1 =    −2·( (A−1) + (A+1)·cos_w0 )
a2 =        (A+1) + (A−1)·cos_w0 − 2·√A·α_S
```

### High shelf

```
b0 =    A·( (A+1) + (A−1)·cos_w0 + 2·√A·α_S )
b1 = −2A·( (A−1) + (A+1)·cos_w0 )
b2 =    A·( (A+1) + (A−1)·cos_w0 − 2·√A·α_S )
a0 =        (A+1) − (A−1)·cos_w0 + 2·√A·α_S
a1 =     2·( (A−1) − (A+1)·cos_w0 )
a2 =        (A+1) − (A−1)·cos_w0 − 2·√A·α_S
```

### LPF / HPF（Filter 用）

```
LPF: b0 = (1−cos_w0)/2   b1 = 1−cos_w0     b2 = (1−cos_w0)/2
HPF: b0 = (1+cos_w0)/2   b1 = −(1+cos_w0)  b2 = (1+cos_w0)/2
共通: a0 = 1 + α_Q        a1 = −2·cos_w0    a2 = 1 − α_Q
```

**すべて `a0` で正規化して保持する**（`b[i] /= a0`、`a[i] /= a0`）。

### 差分方程式（DF2T、正規化後）

```
y[n] = b0·x[n] + s1
s1   = b1·x[n] − a1·y[n] + s2
s2   = b2·x[n] − a2·y[n]
```

### 必須のガード

| ガード | 内容 |
|---|---|
| Nyquist クランプ | `f0 ← min(f0, 0.45·fs)`。44.1 kHz で Filter を 20 kHz まで掃引すると Nyquist を超える |
| 恒等係数 | `|gainDb| < 1e-4` なら `b=[1,0,0]`, `a=[0,0]` を書き込む。演算をスキップできる |
| 安定性 | `|a2| < 1` かつ `|a1| < 1 + a2`（極が単位円内）。テストで全格子を検査する |

### 振幅応答（ヘッドルーム推定で使う）

`H(z) = (b0 + b1 z⁻¹ + b2 z⁻²) / (1 + a1 z⁻¹ + a2 z⁻²)` に `z = e^{jω}` を入れて

```
|H|² = ( (b0 + b1·cosω + b2·cos2ω)² + (b1·sinω + b2·sin2ω)² )
     / ( (1  + a1·cosω + a2·cos2ω)² + (a1·sinω + a2·sin2ω)² )
```

---

## 4. 4バンド EQ

| バンド | ラベル | 種別 | f0 | Q / S | 根拠 |
|---|---|---|---|---|---|
| LOW | 低音域 | **low-shelf** | 100 Hz | S = 0.9 | 端は shelf にする。peaking だとキックの基音より下を上げられない |
| LOW_MID | 低中音域 | **peaking** | 400 Hz | Q = 0.7 | −3 dB 帯域で約1.9オクターブ。隣接バンドと自然に重なる |
| HI_MID | 高中音域 | **peaking** | 2,000 Hz | Q = 0.7 | ボーカルの明瞭度帯 |
| HI | 高音域 | **high-shelf** | 6,000 Hz | S = 0.9 | 8 kHz だと「効かない」印象になる。6 kHz ならシンバル・子音・空気感に届く |

- 中心周波数は概ね等比（100 → 400 → 2,000 → 6,000）
- **ゲイン範囲は ±12 dB**。スライダー位置 `p ∈ [0,1]`（0.5 が中央＝フラット）から
  `gainDb = (p − 0.5) · 24`
- `Q = 1.4`（1オクターブ）にしないのは、4バンドではバンド間に隙間が空き、
  トーンコントロールというより外科手術的な効きになるため
- `S = 0.9` はシェルフのオーバーシュートが出ない上限付近。
  `S = 1.0` ちょうどより僅かに緩めて、極端なゲインでのリンギングを避ける

---

## 5. Filter

`FilterPosition v ∈ [−1, +1]`。`v = 0` は**厳密にバイパス**（恒等係数）。

```
v < 0（LPF）  t = −v ∈ (0, 1]
              fc = 20000 · (200 / 20000)^t          20 kHz → 200 Hz

v > 0（HPF）  t =  v ∈ (0, 1]
              fc = 20 · (4000 / 20)^t               20 Hz → 4 kHz

共通          fc ← min(fc, 0.45·fs)
              Q(t) = 0.707 + (2.0 − 0.707)·t
```

### 設計の要点

- **対数掃引が必須。** 線形にすると、スライダーの上半分でしか音が変わらない
  （人間の周波数知覚は対数）
- LPF 側の始点を Nyquist ぴったりでなく 20 kHz にしてあるのは、`v = 0` を
  別扱い（恒等）にしているため。連続性の破れは 20 kHz 付近なので聴こえない
- HPF の終点 4 kHz は「電話のような細さ」に達する値。これ以上上げると音楽として成立しない
- **レゾナンス**は掃引の深さに比例して 0.707（Butterworth・平坦）から 2.0 まで上げる。
  Q=2 の二次 LPF は fc 付近で約 **+6 dB** のピークを持ち、これが「掃引している感」を作る。
  **このピークはヘッドルーム推定に必ず算入する**（§6）
- **スロープは 12 dB/oct（1セクション）。** 24 dB/oct にしたければ2段カスケードするだけだが、
  v2 では 12 dB/oct にする。効きすぎない掃引に近く、演算も半分

---

## 6. ヘッドルームとプリアンプ

ブーストするとサンプルがフルスケールを超える。**2つのゲインは役割が別物。**

| | プリアンプ | PlayVolume |
|---|---|---|
| 誰が決めるか | **自動**（設定から算出） | ユーザー |
| 値域 | **0 dB 以下のみ**（減衰専用） | **0 dB 以下のみ**（減衰専用） |
| 目的 | ブーストで作った内部ピークを 0 dBFS に収める | 出力音量 |
| UI 表示 | しない | する |

### プリアンプは実際の周波数応答から求める

「正のバンドゲインの総和」のような近似は**過剰に絞りすぎる**
（4バンド全 +12 dB で −48 dB になり、まともに聴けない）。
線形段の合成応答をグリッド上で実際に評価してピークを取る。

```
グリッド: 20 Hz 〜 min(20000, 0.45·fs) を対数等間隔に 128 点

各セクション（EQ 4段 + Filter 1段）の |H(e^{jω})|² を §3 の式で評価
  dB(f) = Σ_sections 10·log10(|H|²)
peakDb  = max over grid of dB(f)

preampDb = −max(0, peakDb + vefxPeakDb)
```

- 128点 × 5セクションの評価は**設定変更のたびに1回だけ**。
  オーディオスレッドではなく係数再構築時に行う。実測で数十マイクロ秒
- この方式の最大の利点は、**「全バンド +12 dB でも合成応答の最大が 0 dB 以下」を
  ユニットテストで機械的に固定できる**こと

### VEFX が持ち込む最大利得

| VEFX | vefxPeakDb | 根拠 |
|---|---|---|
| OFF / EQ ONLY | 0 | |
| CHORUS | +3 | 定ゲインクロスフェード `y = √(1−m)·x + √m·w` の最悪値 √2 |
| FLANGER | +3 | **ウェット側に `(1 − fb)` の前置ゲインを掛けて**コムの共振ピーク `1/(1−fb)` を打ち消す。入れないと fb=0.7 で +10.5 dB を献上することになる |
| DISTORTION | 0 | 波形整形の出力は定義上 ±1 に収まる |
| COMPRESSOR | +6 | メイクアップゲインの上限を +6 dB に制限する |
| GARGLE | 0 | 振幅変調は `m ≤ 1`。増幅しない |

### PlayVolume の写像

```
gainLinear = v²          （v ∈ [0,1]、既定 1.0）
  ⇔ gainDb = 40·log10(v)      v=1.0 → 0 dB、v=0.5 → −12.0 dB、v=0.1 → −40 dB
v = 0 は厳密に無音
```

二乗テーパー（dB で線形の2倍傾き）はフェーダーの慣用で、下側の解像度が上がる。
**0 dB を超えない**ので PlayVolume はクリップ要因にならない。
「大きくする」は端末の音量ボタンの役目と割り切る。

### 最終ガード

プリアンプは線形段のピークしか保証しない。
CHORUS の位相干渉や COMPRESSOR の過渡で稀に超えるので、
**最後にハードクランプ `coerceIn(−1f, 1f)`** を置く。
DISTORTION の内部だけは意図的にソフトクリップ（§7.3）を使う。

### ジッパーノイズ対策

総合ゲイン（プリアンプ × PlayVolume）は**サンプル単位でランプ**する。

```
g[n] = g[n−1] + (target − g[n−1])·(1 − α)      α = exp(−1 / (τ·fs))、τ = 20 ms
```

biquad 係数の急変によるクリックは、EQ を動かす頻度が低いため v2 では対策しない。
Filter の高速掃引でパチつきが出たら、**カットオフ自体を τ=20 ms の一次平滑に通し、
64 サンプルごとに係数を再計算する**（将来の対処として記録）。

---

## 7. VEFX

`d` は `EffectAmount.value ∈ [0,1]`。

### 7.1 CHORUS

```
遅延 d(n) = D0 + Dm·sin(2π·f_lfo·n/fs)      D0 = 20 ms、Dm = 6 ms · d、f_lfo = 0.6 Hz
読み出しは小数遅延の線形補間
ステレオは LFO 位相をチャンネルごとに 90° ずらす（広がり）
出力  y = √(1−m)·x + √m·w                    m = 0.5·d（定ゲインクロスフェード）
```

難易度 **中** ／ バッファ 40 ms（最大構成 192 kHz × 8ch で約 246 KB）／ CPU **低**

### 7.2 FLANGER

```
遅延 d(n) = D0 + Dm·sin(2π·f_lfo·n/fs)      D0 = 3 ms、Dm = 2.5 ms · d、f_lfo = 0.25 Hz
フィードバック fb = 0.7·d
書き込み  buffer[w] = x + fb·w_read
出力      y = √(1−m)·x + √m·(1 − fb)·w_read      m = 0.5·d
```

`(1 − fb)` のウェット前置ゲインが**ヘッドルーム献上を +10.5 dB から +3 dB に下げる要点**。

難易度 **中**（`DelayLine` を CHORUS と共有）／ バッファ 6 ms（約 37 KB）／ CPU **低**

### 7.3 DISTORTION

```
drive g = 1 + 24·d
u = g·x

三次ソフトクリッパ（乗算のみ。exp / tanh を使わない）
  |u| < 1/3      → y = 2u
  1/3 ≤ |u| < 2/3 → y = sign(u)·(3 − (2 − 3|u|)²)/3
  |u| ≥ 2/3      → y = sign(u)

メイクアップ  y ← y / √g                    （過補正しない控えめな補償）
後段 DC ブロッカ    y[n] = x[n] − x[n−1] + R·y[n−1]、R = 1 − 2π·20/fs
後段 アンチエイリアス LPF   fc = min(16 kHz, 0.45·fs)、Q = 0.707
```

**`tanh` を使わない理由**: 96 kHz ステレオで毎秒 19.2 万回の `Math.tanh` は無駄。
三次多項式なら乗算数回で同等の質感が得られる。

**エイリアシングは完全には消せない**（オーバーサンプリングしないため）。
高ドライブ・44.1 kHz 素材でざらつきが出る。将来 2〜4 倍オーバーサンプリングで解決する。

難易度 **低**（整形自体は無状態）／エイリアス対策込みで **中** ／ CPU **低〜中**

### 7.4 COMPRESSOR

```
検出   x_pk = max over channels |x|          （ステレオリンク＝定位が動かない）
しきい値 thr_dB = −6 − 24·d                  （−6 → −30 dB）
レシオ  R = 1 + 7·d                          （1:1 → 8:1）
ニー    W = 6 dB
時定数  t_a = 10 ms、t_r = 150 ms

over  = 20·log10(env) − thr_dB
gc_dB = over ≤ −W/2 : 0
      = over ≥ +W/2 : over·(1/R − 1)
      = それ以外     : (1/R − 1)·(over + W/2)² / (2W)      （ソフトニー）

α_a = exp(−1/(t_a·fs)),  α_r = exp(−1/(t_r·fs))
g_dB[n] = (gc_dB < g_dB[n−1]) ? α_a·g_dB[n−1] + (1−α_a)·gc_dB
                              : α_r·g_dB[n−1] + (1−α_r)·gc_dB

makeup_dB = min(6, −thr_dB·(1 − 1/R)·0.6)
y = x · 10^((g_dB + makeup_dB)/20)
```

**32 サンプルのサブブロック単位でゲインを計算し、ブロック内は線形補間する。**
`pow` の呼び出しが 1/32 になり、CPU が中→低に落ちる。
過渡応答の劣化は 32/44100 = 0.7 ms で無視できる。

難易度 **中〜高** ／ バッファなし ／ CPU **中**（サブブロック化で **低**）

### 7.5 GARGLE

> **IIDX の GARGLE の中身に確証はない。**
> 名称は DirectSound の `IDirectSoundFXGargle`（1〜1000 Hz の矩形波または三角波で
> 振幅を変調する）に由来すると考えられ、聴感上も断続的なうねりであることから、
> **振幅変調（トレモロ）として近似する。**

```
波形       w(n) = 三角波 ∈ [0,1]      （矩形波はエッジで広帯域のクリックを出す）
変調周波数  f_mod = 20 Hz 固定         （DirectSound の既定値に合わせる）
深さ       depth = 0.9·d
出力       y = x · (1 − depth·(1 − w(n)))
```

矩形波を使いたい場合は遷移を 1 ms で線形に鈍らせること
（そうしないとクリックがノイズとして乗る）。

スライダーで `f_mod` を 4 → 30 Hz 対数掃引する案も検討したが、
**1本のスライダーで2つの量を動かすと再現性が悪い**ため、深さのみを可変にする。

難易度 **低** ／ バッファなし ／ CPU **極小** ／ ヘッドルーム消費 **なし**

---

## 8. サンプリングレート変化への対応

`onConfigure(inputAudioFormat)` は**トラック切り替えのたびに**呼ばれる。
実ライブラリは 44.1 / 48 / 88.2 / 96 kHz が混在（ハイレゾ 330 曲＝16%）するため、
アルバムを跨ぐ再生でレートは実際に変わる。

### レート変更時に必ず再計算が必要な量（チェックリスト）

| 量 | 式 |
|---|---|
| 全 biquad の角周波数 | `w0 = 2π·f0/fs` |
| Nyquist クランプ | `f0 ← min(f0, 0.45·fs)` |
| ゲインランプの平滑係数 | `α = exp(−1/(τ·fs))`、τ = 20 ms |
| コンプのアタック / リリース | `α_a = exp(−1/(t_a·fs))`、`α_r = exp(−1/(t_r·fs))` |
| LFO の位相増分 | `Δφ = 2π·f_lfo/fs` |
| 遅延線の長さ（サンプル） | `N = round(t_ms·fs/1000)` |
| DC ブロッカ | `R = 1 − 2π·20/fs` |

### `onConfigure` でやること

1. 形式検証（対応外なら `AudioFormat.NOT_SET` を返して黙って無効化）
2. **「適用済み設定」の参照を `null` にする**（次の `queueInput` で全係数を強制再計算）
3. 出力形式として入力形式をそのまま返す
4. **配列は作り直さない**（最大構成で確保済み。§9）

### `onFlush()` でやること（シーク・トラック切替時）

前の曲のフィルタ記憶が残るとシーク直後にクリックやブーミングが出る。

- 全 `BiquadState` をゼロクリア
- 全 `DelayLine` をゼロクリア、書き込み位置を 0 に
- `Lfo` の位相、`EnvelopeFollower` の値、`DcBlocker` の状態をリセット
- `GainRamp` は**目標値に飛ばす**（ランプを飛ばす）

### チャンネル対応

- `channelCount` は `onConfigure` で得る。1（モノラル）〜8 に対応
- **状態はチャンネル別に持つ。** 共有すると左右が混ざる
- **係数はチャンネル間で共有する**（同じ設定なので）。
  「係数は共有、状態だけチャンネル別」という構造を明示する
- インタリーブ PCM なので、内部ループは `for (frame) for (ch)` の順で
  `sample[frame*channels + ch]` を触る

---

## 9. スレッドと割り当て

```
UI スレッド            アプリスコープ              オーディオスレッド
AudioEffectViewModel                              NutEffectAudioProcessor
   │ update(settings)                                     │
   ▼                                                      │
AudioEffectRepository ──▶ EffectSettingsApplier            │
   （DataStore）           │ collect                       │
                           ▼                               │
                     EffectSettingsBus                     │
                     AtomicReference<EffectSettings> ──────┘  1バッファ1回だけ読む
```

| 規則 | 内容 |
|---|---|
| 共有可変状態は1個だけ | `AtomicReference<EffectSettings>`。積む値は**全フィールド `val` の不変オブジェクト**なので、部分構築されたオブジェクトが見える危険がない |
| **ロックを使わない** | オーディオスレッドで `Mutex` / `synchronized` を取ると、優先度の低いスレッドに待たされてバッファアンダーラン（音飛び）になる |
| **割り当てをしない** | `queueInput` 中に配列・オブジェクトを作らない。GC のポーズがそのまま音飛びになる。係数の再計算は**確保済みの `DoubleArray` に書き込む** |
| 再計算のタイミング | `queueInput` の冒頭で `bus.current()` を読み、**参照の同一性（`!==`）**で前回と比較。違っていればその場で再構築。ユーザーがスライダーを動かしたときだけ発生し、数マイクロ秒 |
| I/O を呼ばない | DataStore / Room / ログ出力をオーディオスレッドから呼ばない |
| `onConfigure` / `onFlush` / `onReset` | 再生スレッド上だがバッファ境界。ここでの初期化・ゼロクリアは許容（media3 自身も同様） |

### `var` をゼロに保つ具体策

DSP は本質的に可変状態の塊なので、ここが設計の勘所になる。

1. **可変スカラは1要素のプリミティブ配列に持つ。**
   `DoubleArray(1)` の要素書き換えは `var` ではなく、
   「`val` 参照の中身を差し替える」という [06 §1.2](06-coding-standards.md) の考え方そのもの。
   ただし濫用を防ぐため `playback/effect/dsp/` 配下に限定し、宣言の直上に理由を書く

2. **裸の添字を避け、状態ごとに小さなクラスを切る**（[06 §2.1](06-coding-standards.md)）。

   | クラス | 中身（すべて `val`） |
   |---|---|
   | `BiquadCoefficients` | `DoubleArray(3)` の b、`DoubleArray(2)` の a（a0 正規化済み） |
   | `BiquadState` | `DoubleArray(2)`（DF2T の s1, s2） |
   | `DelayLine` | `FloatArray` の buffer、`IntArray(1)` の書き込み位置 |
   | `Lfo` | `DoubleArray(1)` の位相 |
   | `EnvelopeFollower` | `FloatArray(1)` のレベル |
   | `DcBlocker` | `FloatArray(1)` × 2 |
   | `GainRamp` | `FloatArray(1)` の現在値 |

3. **最大構成で1度だけ確保する。**
   `MAX_CHANNELS = 8`、`MAX_SAMPLE_RATE = 192_000`。
   レートやチャンネル数が変わっても作り直さない。

   ```
   CHORUS  40 ms × 192 kHz × 8ch × 4B ≒ 246 KB
   FLANGER  6 ms × 192 kHz × 8ch × 4B ≒  37 KB
   合計 300 KB 未満
   ```

   これが `var` を1つも使わずに済むことの対価。安い。
   結果として処理器のフィールドはすべて `val` になり、`lateinit` も不要になる

4. **設定の受け渡しは `AtomicReference`。**
   `@Volatile var` は規約違反だが、`val ref = AtomicReference<EffectSettings>` なら
   `val` のまま安全な公開が得られる。読みは1バッファに1回なのでコストは無視できる

### 設定を流す配線をどこに置くか

`EffectSettingsApplier` を独立クラスにし、`NutPlayerApp.onCreate()` から `start()` する。

| 案 | 評価 |
|---|---|
| **`EffectSettingsApplier` を Application から start（採用）** | 責務が1つ。フェイク Repository + `TestScope` でユニットテストできる。**最初のバッファが鳴る前に確実に設定が載っている**ことを保証できる |
| `PlaybackService` が collect | サービスが動いていない間の設定変更を取り逃す。方式 B ではサービスがエフェクトを知る必要がないのに知ることになる |
| `EffectSettingsBus` の `init {}` で collect | コンストラクタで副作用。テストで止められない |
| ViewModel が Repository と Bus の両方に書く | 真実が2つになる。アプリ起動直後（画面を開く前）に保存済み設定が反映されない |
| 処理器が自分で collect | DSP クラスにコルーチンが入り込む |

---

## 10. 将来 ECHO / REVERB を足すとき

**`Vefx` に1行足すと、コンパイラが追加漏れを全部指摘する。**

```
1. domain/audio/Vefx.kt に data class Echo(override val depth: EffectAmount) : Modulated
       ↓
2. playback/effect/dsp/EffectChain.kt          の when が赤くなる → DSP を書いて分岐を足す
3. playback/effect/dsp/HeadroomEstimator.kt    の when が赤くなる → vefxPeakDb を足す
4. data/preference/model/EffectSettingsPayload.kt の when が赤くなる → 文字列名を足す
5. ui/screen/effect/VefxKind.kt                の when が赤くなる → 表示名とチップを足す
```

保存形式の前方互換（未知の種別 → `OFF` に落として他のフィールドは保持）があるため、
新しい種別を保存した端末から旧版に戻しても EQ 設定は消えない。

**注意点**: 時間系は遅延線が大きい。
§9 の「最大構成で1度だけ確保する」方針を守ると、ECHO の 1.5 秒は
192 kHz × 2ch で約 2.3 MB になる。`MAX_CHANNELS = 8` のままだと 9 MB を超えるため、
**ECHO 以降を入れる際は遅延線だけチャンネル数上限を分けるか、
確保方針そのものを見直す**必要がある。

---

## 関連

- [ADR-0012: エフェクトを Media3 の AudioProcessor で自前実装する](adr/0012-implement-effects-with-media3-audioprocessor.md)
- [ADR-0013: エフェクト構成を IIDX の VEFX に倣う](adr/0013-model-effects-after-iidx-vefx.md)
- [03. 詳細設計 §3.4, §5.6](03-detailed-design.md)
- [06. コーディング規約 §7](06-coding-standards.md)
