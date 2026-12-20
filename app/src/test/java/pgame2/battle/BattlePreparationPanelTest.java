package pgame2.battle;

import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BattlePreparationPanelTest {
    /** 非同期予測後の戦法変更が表情を更新し、確定までは外部へ通知しない。 */
    @Test void selectionUpdatesIllustrationBeforeConfirmation() throws Exception {
        var encounter = new BattleEncounter(new BattleFighter("主人公", 75, BattleStats.INITIAL, BattleAbilities.NONE),
                100, EnemyCatalog.ALL.getFirst());
        var selected = new AtomicReference<BattleStrategy>();
        var ready = new CountDownLatch(1);
        var panel = new BattlePreparationPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new BattlePreparationPanel(encounter, 131, selected::set);
            var start = collect(panel[0], JButton.class).getFirst();
            start.addPropertyChangeListener("enabled", event -> { if (start.isEnabled()) ready.countDown(); });
            if (start.isEnabled()) ready.countDown();
        });
        assertTrue(ready.await(20, TimeUnit.SECONDS), "予測が完了すること");
        SwingUtilities.invokeAndWait(() -> {
            assertNull(selected.get());
            assertTrue(collect(panel[0], JLabel.class).stream().anyMatch(l -> l.getText().contains("青ざめてプルプル")));
            var expression = collect(panel[0], JLabel.class).stream().filter(l -> l.getText().contains("青ざめてプルプル")).findFirst().orElseThrow();
            var frightenedIcon = expression.getIcon();
            assertNotNull(frightenedIcon);
            render(panel[0], "battle-preparation");
            var choices = collect(panel[0], JRadioButton.class);
            choices.get(2).doClick();
            assertTrue(collect(panel[0], JLabel.class).stream().anyMatch(l -> l.getText().contains("冷や汗")));
            assertTrue(collect(panel[0], JLabel.class).stream().anyMatch(l -> l.getText().contains("成功率1%")));
            assertNotNull(expression.getIcon());
            assertNotSame(frightenedIcon, expression.getIcon());
            render(panel[0], "battle-preparation-escape");
            choices.get(3).doClick();
            assertTrue(collect(panel[0], JLabel.class).stream().anyMatch(l -> l.getText().contains("余裕そう")));
            assertTrue(collect(panel[0], JLabel.class).stream().anyMatch(l -> l.getText().contains("66 PLNを放棄")));
            assertNull(selected.get());
            collect(panel[0], JButton.class).getFirst().doClick();
            assertEquals(BattleStrategy.ABANDON_PLUN, selected.get());
            panel[0].removeNotify();
        });
    }

    /** タフさ0では回避だけが有効で、予測の完了を待たず回避できる。 */
    @Test void zeroToughnessOnlyEnablesAbandonment() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var encounter = new BattleEncounter(new BattleFighter("主人公", 100, new BattleStats(20, 10, 0, 75),
                    BattleAbilities.NONE), 100, EnemyCatalog.ALL.getFirst());
            var selected = new AtomicReference<BattleStrategy>();
            var panel = new BattlePreparationPanel(encounter, 0, selected::set);
            var choices = collect(panel, JRadioButton.class);
            assertEquals(1, choices.stream().filter(Component::isEnabled).count());
            assertTrue(choices.getLast().isSelected());
            collect(panel, JButton.class).getFirst().doClick();
            assertEquals(BattleStrategy.ABANDON_PLUN, selected.get());
            panel.removeNotify();
        });
    }

    /** 全敵の素材を読み込み、観戦画面を実際の寸法で描画できる。 */
    @Test void battleDialogRendersEveryEnemyWithArtwork() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
          for (var enemy : EnemyCatalog.ALL) {
            assertNotNull(enemy.imageName());
            assertTrue(BattleArtwork.image(enemy.imageName()).getColorModel().hasAlpha());
            var battle = new AutoBattle(new BattleFighter("主人公", 75, BattleStats.INITIAL, BattleAbilities.NONE),
                    enemy.fighter(), BattleStrategy.FIGHT, new Random(1));
            battle.advanceTo(2);
            var dialog = new BattleDialog(null, battle, enemy);
            try {
                dialog.getContentPane().setSize(1080, 680);
                render(dialog.getContentPane(), "battle-dialog-" + EnemyCatalog.ALL.indexOf(enemy));
            } finally {
                dialog.dispose();
            }
          }
          for (var value : BattlePrediction.Expression.values()) {
              var image = BattleArtwork.image(BattleArtwork.expressionPath(value));
              assertTrue(image.getColorModel().hasAlpha());
              assertEquals(0, image.getRGB(0, 0) >>> 24);
          }
        });
    }

    /** 検証用の画像をビルド出力へ保存する。 */
    private static void render(Container component, String name) {
        if (component instanceof BattlePreparationPanel) component.setSize(component.getPreferredSize());
        layout(component);
        var image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try { component.printAll(graphics); } finally { graphics.dispose(); }
        try {
            Path output = Path.of("build", "reports", name + ".png");
            Files.createDirectories(output.getParent());
            ImageIO.write(image, "png", output.toFile());
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    /** 未表示のコンテナも子部品までレイアウトする。 */
    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) if (child instanceof Container container) layout(container);
    }

    /** 操作対象の部品を再帰的に収集する。 */
    private static <T extends Component> List<T> collect(Container parent, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container container) result.addAll(collect(container, type));
        }
        return result;
    }
}
