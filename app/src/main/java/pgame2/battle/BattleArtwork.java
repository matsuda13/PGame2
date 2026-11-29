package pgame2.battle;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

/** 戦闘素材を共有し、縦横比と透明度を保って表示する。 */
public final class BattleArtwork {
    /** 同じ素材を画面ごとに再読込しないためのキャッシュ。 */
    private static final Map<String, BufferedImage> IMAGES = new HashMap<>();

    private BattleArtwork() { }

    /** 必須素材の欠落・破損を明示して読み込む。 */
    public static synchronized BufferedImage image(String name) {
        return IMAGES.computeIfAbsent(name, key -> {
            var url = BattleArtwork.class.getResource("/pgame2/battle/" + key);
            if (url == null) throw new IllegalStateException("戦闘素材がありません: " + key);
            try {
                var image = ImageIO.read(url);
                if (image == null) throw new IllegalStateException("戦闘素材を読み込めません: " + key);
                return image;
            } catch (IOException exception) {
                throw new IllegalStateException("戦闘素材の読み込みに失敗: " + key, exception);
            }
        });
    }

    /** 指定枠に収まる大きさへ、縦横比を保って縮小する。 */
    public static ImageIcon icon(String name, int width, int height) {
        var image = image(name);
        double scale = Math.min(width / (double) image.getWidth(), height / (double) image.getHeight());
        return new ImageIcon(image.getScaledInstance(Math.max(1, (int) (image.getWidth() * scale)),
                Math.max(1, (int) (image.getHeight() * scale)), Image.SCALE_SMOOTH));
    }

    /** 表情の判定結果を対応する素材へ結び付ける。 */
    public static String expressionPath(BattlePrediction.Expression expression) {
        return "expressions/" + switch (expression) {
            case RELAXED -> "relaxed.png";
            case SWEATING -> "sweating.png";
            case TREMBLING -> "trembling.png";
        };
    }
}
