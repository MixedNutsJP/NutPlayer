package com.mixednuts.nutplayer.desktop.log

/**
 * **標準でも出す `INFO`**（docs/adr/0082 決定4）。
 *
 * ここに**数え上げたものだけ**が標準の組に入る。
 * 列挙にしてあるのは「一部の INFO」を実装のその場その場で決めないため。
 * **ここに無い `INFO` は調査用でしか出ない。**
 *
 * 足すときは docs/adr/0082 決定4 の表と docs/03 の節も直すこと。
 * **片方だけ増えると、文書が嘘になる。**
 */
enum class Milestone {

    /** 起動した。版と機械は [LogHeader] が持つ。 */
    STARTUP,

    /** 終えた。鳴らした曲数と稼働時間。 */
    SHUTDOWN,

    /** 出所が決まった。`LIBRARY [source=…, root=…, tracks=…]` */
    LIBRARY,

    /** 出力機器を開いた。`AUDIO [機器名, …Hz, …ch, …]` */
    AUDIO,

    /** 更新確認の結果。`UPDATE [latest=…, current=…, action=…]` */
    UPDATE,
}
