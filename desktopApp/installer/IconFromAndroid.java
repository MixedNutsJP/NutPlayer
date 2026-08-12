/*
 * Android 版のアイコンから Windows 用の .ico を起こす（docs/adr/0053 の追記）。
 *
 * **手で似せない。** 見た目を合わせにいくと必ずずれる。
 * Android 側の実体（`androidApp/src/main/res/`）に書いてある値だけを写す。
 *
 *   背景  values/colors.xml       ic_launcher_background = #1B1B23
 *   前景  drawable/ic_launcher_foreground.xml  108x108 の viewport に白いパス1本
 *   形    mipmap-anydpi-v26/ic_launcher.xml    adaptive-icon（端末側で円に切られる）
 *
 * adaptive-icon は 108x108 のうち**中央 72x72 だけが見える**（外周 18 は
 * 端末のマスクで落ちる）。ここでも同じ範囲を切り出し、円に収める。
 * そうしないと Windows 側だけ余白が広く、別のアイコンに見える。
 *
 * 走らせ方（JDK 11 以降。単一ファイルのまま実行できる）:
 *
 *   java desktopApp/installer/IconFromAndroid.java desktopApp/installer/NutPlayer.ico
 *
 * **2つ出す。**
 *
 *   NutPlayer.ico                     インストーラと exe（Windows のシェルが読む）
 *   src/main/resources/icon.png       窓とタスクバー（Compose が読む）
 *
 * 窓のアイコンは exe の埋め込みとは別物で、AWT の窓へ渡す必要がある。
 * **同じ絵を2度描かない**ように、どちらもここから出す。
 *
 * **Android のアイコンを変えたときだけ走らせる。** 出力はリポジトリへ入れてある
 * （ビルドのたびに作らないのは、これが「素材」であってビルドの生成物ではないため）。
 */

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

public final class IconFromAndroid {

    /** `values/colors.xml` の `ic_launcher_background`。 */
    private static final Color BACKGROUND = new Color(0x1B, 0x1B, 0x23);

    /** `ic_launcher_foreground.xml` の `fillColor`。 */
    private static final Color FOREGROUND = Color.WHITE;

    /** ベクタの viewport。 */
    private static final double VIEWPORT = 108.0;

    /** adaptive-icon で実際に見える範囲（中央 72x72）。 */
    private static final double VISIBLE = 72.0;

    /**
     * Windows が使う大きさ。**小さい方も入れる。**
     * 256 だけ入れて縮小させると、16px でつぶれて何か分からなくなる。
     */
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    /** 窓とタスクバー用の1枚。縮小は Compose に任せるので大きめに取る。 */
    private static final int WINDOW_ICON_SIZE = 256;

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length > 0 ? args[0] : "NutPlayer.ico");

        List<byte[]> pngs = new ArrayList<>();
        for (int size : SIZES) {
            pngs.add(toPng(render(size)));
        }
        writeIco(output, pngs);

        System.out.println("OK: " + output.toAbsolutePath() + " (" + SIZES.length + " 枚)");

        /*
         * 窓とタスクバー用。**Compose は .ico を読めない**ので PNG で置く。
         * 大きいものを1枚だけ渡し、縮小は Compose に任せる
         * （窓のアイコンは 16px まで潰れないので、.ico ほど段階が要らない）。
         */
        Path windowIcon = output.resolveSibling("..").resolve("src/main/resources/icon.png")
            .normalize();
        Files.createDirectories(windowIcon.getParent());
        Files.write(windowIcon, toPng(render(WINDOW_ICON_SIZE)));
        System.out.println("OK: " + windowIcon.toAbsolutePath());
    }

    private static BufferedImage render(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // 端末のマスクと同じく円に収める。角は透過のまま残す。
        g.setColor(BACKGROUND);
        g.fill(new Ellipse2D.Double(0, 0, size, size));

        /*
         * viewport の中央 72x72 を size へ写す。
         * 108 の座標そのままで描き、変換で切り出す。
         */
        double scale = size / VISIBLE;
        double offset = (VIEWPORT - VISIBLE) / 2.0;
        g.scale(scale, scale);
        g.translate(-offset, -offset);

        g.setColor(FOREGROUND);
        g.fill(eighthNote());

        g.dispose();
        return image;
    }

    /**
     * `ic_launcher_foreground.xml` の pathData をそのまま写したもの。
     *
     * <pre>
     * M62,30 L62,63.5 A11,9 0 1 0 68,71.5 L68,44 L78,48 L78,38 Z
     * </pre>
     *
     * **円弧は線分で近似する。** `Arc2D` は角度の向きの約束が
     * SVG と違い、取り違えても「それらしい形」が出てしまって気づきにくい。
     * 媒介変数で置くほうが写し間違えようがない。
     */
    private static Path2D eighthNote() {
        Path2D path = new Path2D.Double();
        path.moveTo(62, 30);
        path.lineTo(62, 63.5);
        arcTo(path, 62, 63.5, 11, 9, true, false, 68, 71.5);
        path.lineTo(68, 44);
        path.lineTo(78, 48);
        path.lineTo(78, 38);
        path.closePath();
        return path;
    }

    /**
     * SVG の楕円弧（端点指定）を中心指定へ直して線分で置く。
     * W3C SVG 1.1 の実装ノート F.6.5 のとおり。回転角は 0 に限る。
     */
    private static void arcTo(
        Path2D path,
        double x1, double y1,
        double rx, double ry,
        boolean largeArc, boolean sweep,
        double x2, double y2
    ) {
        double dx2 = (x1 - x2) / 2.0;
        double dy2 = (y1 - y2) / 2.0;

        // 半径が足りなければ広げる（F.6.6）。
        double lambda = (dx2 * dx2) / (rx * rx) + (dy2 * dy2) / (ry * ry);
        if (lambda > 1) {
            double factor = Math.sqrt(lambda);
            rx *= factor;
            ry *= factor;
        }

        double numerator = rx * rx * ry * ry - rx * rx * dy2 * dy2 - ry * ry * dx2 * dx2;
        double denominator = rx * rx * dy2 * dy2 + ry * ry * dx2 * dx2;
        double coefficient = Math.sqrt(Math.max(0, numerator / denominator));
        if (largeArc == sweep) {
            coefficient = -coefficient;
        }

        double cxPrime = coefficient * rx * dy2 / ry;
        double cyPrime = -coefficient * ry * dx2 / rx;
        double cx = cxPrime + (x1 + x2) / 2.0;
        double cy = cyPrime + (y1 + y2) / 2.0;

        double theta1 = Math.atan2((dy2 - cyPrime) / ry, (dx2 - cxPrime) / rx);
        double theta2 = Math.atan2((-dy2 - cyPrime) / ry, (-dx2 - cxPrime) / rx);
        double delta = theta2 - theta1;
        if (!sweep && delta > 0) {
            delta -= 2 * Math.PI;
        } else if (sweep && delta < 0) {
            delta += 2 * Math.PI;
        }

        int steps = 256;
        for (int i = 1; i <= steps; i++) {
            double theta = theta1 + delta * i / steps;
            path.lineTo(cx + rx * Math.cos(theta), cy + ry * Math.sin(theta));
        }
    }

    private static byte[] toPng(BufferedImage image) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    /**
     * ICO を組み立てる。**中身は PNG のまま入れる**（Vista 以降が読める）。
     *
     * 見出し6バイト → 1枚 16 バイトの目録 → 実体、の順。
     * 256px は幅・高さの欄に 0 と書く決まり（1バイトに収まらないため）。
     */
    private static void writeIco(Path output, List<byte[]> pngs) throws Exception {
        try (OutputStream file = new FileOutputStream(output.toFile());
             DataOutputStream out = new DataOutputStream(file)) {

            writeShortLE(out, 0);              // 予約
            writeShortLE(out, 1);              // 種別: アイコン
            writeShortLE(out, pngs.size());

            int offset = 6 + 16 * pngs.size();
            for (int i = 0; i < pngs.size(); i++) {
                int size = SIZES[i];
                out.writeByte(size >= 256 ? 0 : size);   // 幅
                out.writeByte(size >= 256 ? 0 : size);   // 高さ
                out.writeByte(0);                        // 色数（32bit なので 0）
                out.writeByte(0);                        // 予約
                writeShortLE(out, 1);                    // プレーン数
                writeShortLE(out, 32);                   // ビット数
                writeIntLE(out, pngs.get(i).length);
                writeIntLE(out, offset);
                offset += pngs.get(i).length;
            }
            for (byte[] png : pngs) {
                out.write(png);
            }
        }
    }

    private static void writeShortLE(DataOutputStream out, int value) throws Exception {
        out.writeByte(value & 0xFF);
        out.writeByte((value >> 8) & 0xFF);
    }

    private static void writeIntLE(DataOutputStream out, int value) throws Exception {
        out.writeByte(value & 0xFF);
        out.writeByte((value >> 8) & 0xFF);
        out.writeByte((value >> 16) & 0xFF);
        out.writeByte((value >> 24) & 0xFF);
    }

    private IconFromAndroid() {
    }
}
