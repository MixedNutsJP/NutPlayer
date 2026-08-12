# nutaudio.dll をビルドする。
#
# CMake を持ち込まず、MSVC の cl.exe を直接叩く。
# ソースは 2 ファイルだけなので、ビルドシステムを1つ増やすほどの構成ではない。
#
#   nutaudio.c   miniaudio を取り込む（デコードと共有モード）
#   nutwasapi.c  排他モードを自前で叩く（docs/adr/0050）
#
# **同じ翻訳単位にできない。** miniaudio は COM の宣言を自前で持っており、
# 本物の mmdeviceapi.h / audioclient.h と衝突する。
#
#   pwsh native\build.ps1
#
# 出力: native\build\nutaudio.dll
#
# miniaudio は native\miniaudio.h に**版を固定して同梱**してある。
# ビルドにネットワークが要らない状態を保つため（docs/adr/0034）。

$ErrorActionPreference = "Stop"

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$out = Join-Path $here "build"
New-Item -ItemType Directory -Force $out | Out-Null

# vcvars を通すのは、cl.exe が INCLUDE / LIB を環境変数から取るため。
$vcvars = Get-ChildItem "C:\Program Files\Microsoft Visual Studio\*\*\VC\Auxiliary\Build\vcvars64.bat" -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
if (-not $vcvars) {
    throw "vcvars64.bat が見つからない。Visual Studio の C++ ワークロードを入れること。"
}

# /utf-8   ソースは UTF-8。付けないと CP932 と誤読され、日本語コメントで警告が出る
# /O2      最適化。DSP は Kotlin 側だが、デコードはここで走る
# /MD      CRT を DLL で参照する。JVM と同居させるので静的リンクにしない
# /DNDEBUG assert を落とす
#
# パスは**前向きスラッシュ**で渡す。cmd に渡す1本の文字列なので、
# 末尾の円記号が直後の引用符を潰してしまう。
$hereF = $here.Replace('\', '/')
$outF = $out.Replace('\', '/')
$cl = "cl.exe /nologo /utf-8 /O2 /MD /DNDEBUG /LD `"$hereF/nutaudio.c`" `"$hereF/nutwasapi.c`" " +
      "/I`"$hereF`" /Fe:`"$outF/nutaudio.dll`" /Fo:`"$outF/`" " +
      "/link ole32.lib user32.lib advapi32.lib avrt.lib"

cmd.exe /c "call `"$vcvars`" >nul 2>&1 && $cl"
if ($LASTEXITCODE -ne 0) { throw "ビルドに失敗した (exit $LASTEXITCODE)" }

$dll = Join-Path $out "nutaudio.dll"
if (-not (Test-Path $dll)) { throw "nutaudio.dll が生成されていない" }
"OK: $dll ($([math]::Round((Get-Item $dll).Length / 1KB)) KB)"
