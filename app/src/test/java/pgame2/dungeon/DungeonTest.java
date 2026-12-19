package pgame2.dungeon;

import java.awt.Container;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import pgame2.battle.*;
import pgame2.gameflow.GameSession;
import pgame2.item.Item;
import static org.junit.jupiter.api.Assertions.*;
import static pgame2.battle.AutoBattle.Outcome.*;
import static pgame2.battle.BattleStrategy.*;
import static pgame2.dungeon.DungeonRun.Room.*;

/** 地下水路と町・戦闘の境界を検証する。 */
class DungeonTest {
    /** 戦闘の倍率と敵配置を独立して固定する。 */
    private static class Rolls extends Random {
        /** 乱数の呼び出し回数。 */
        int calls;
        /** 敗北再現時のみ同速の後攻へ最大倍率を与える。 */
        boolean lose;

        @Override public int nextInt(int bound) {
            return lose && bound == 21 ? calls++ % 2 * 20 : 0;
        }
    }

    /** 残り時間だけを変えて準備する。 */
    private GameSession game(int hours, Rolls rolls) {
        var game = new GameSession(rolls, new Random(10), new Random() {
            /** 戦闘の調整値に依存しすぎないよう、石橋はイノシシを選ぶ。 */
            private int slot;
            @Override public int nextInt(int bound) { return slot++ % 3 == 1 ? 1 : 0; }
        });
        game.changeHours(BigDecimal.valueOf(hours - game.getHours()));
        return game;
    }

    /** 観戦終了まで町と帰還を禁止する。 */
    private void fight(GameSession game, DungeonRun.Room room, AutoBattle.Outcome expected) {
        game.startDungeonBattle(room, FIGHT);
        assertFalse(game.shouldEndDay());
        assertThrows(IllegalStateException.class, game::nextDay);
        assertThrows(IllegalStateException.class, game::returnFromDungeon);
        assertEquals(200, game.getPendingBattle().playerHp());
        game.getPendingBattle().advanceTo(100);
        assertEquals(expected, game.getPendingBattle().outcome());
        game.confirmBattleResult();
        assertThrows(IllegalStateException.class, game::confirmBattleResult);
    }

    /** 入口と戦法の比較は無料。道を飛ばしたり放棄したりできない。 */
    @Test void previewAndCancel() {
        var game = game(1, new Rolls());
        var map = game.dungeon();
        var encounter = game.previewDungeon(CELLAR);
        assertEquals(45, encounter.enemy().fighter().maxBattleHp());
        assertEquals(180, EnemyCatalog.ALL.stream().filter(e -> e.id() == encounter.enemy().id())
                .findFirst().orElseThrow().fighter().maxBattleHp());
        for (var strategy : BattleStrategy.values()) BattlePrediction.simulate(encounter, strategy);
        assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(CELLAR, FIGHT));
        assertSame(map, game.dungeon());
        assertEquals(1, game.getHours());
        game.changeHours(BigDecimal.ONE);
        assertThrows(IllegalArgumentException.class, () -> game.startDungeonBattle(CELLAR, ABANDON_PLUN));
        assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(GATE, FIGHT));
        assertFalse(game.dungeonUsed());
        assertEquals(2, game.getHours());
        assertEquals(100, game.getPlun());
        assertFalse(game.hasPendingEncounter());
    }

    /** 最後の2時間を使い切ったときは生活費より先に精算する。 */
    @Test void returnBeforeDayEnd() {
        for (int hours : new int[] {2, 4, 6}) {
            var game = game(hours, new Rolls());
            game.changePlun(BigDecimal.valueOf(-60));
            var map = game.dungeon();
            fight(game, CELLAR, VICTORY);
            if (hours >= 4) {
                assertEquals(40, game.getPlun());
                assertThrows(IllegalStateException.class, game::nextDay);
                assertThrows(IllegalStateException.class, () -> game.execute(GameSession.Action.REST));
                assertThrows(IllegalStateException.class, () -> game.purchase(Item.HOURGLASS));
                fight(game, BRIDGE, VICTORY);
            }
            if (hours == 6) fight(game, GATE, VICTORY);
            int earned = hours == 2 ? 20 : hours == 4 ? 55 : 145;
            assertTrue(game.shouldEndDay());
            assertThrows(IllegalStateException.class, game::returnFromDungeon);
            assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(CELLAR, FIGHT));
            assertEquals(40 + earned, game.getPlun());
            assertTrue(game.dungeonSummary().contains(hours + "時間"));
            game.nextDay();
            assertEquals(40 + earned - 50, game.getPlun());
            assertEquals(100, game.getHp());
            assertEquals(hours == 6, game.conquered());
            assertFalse(game.dungeonUsed());
            assertNotSame(map, game.dungeon());
            fight(game, CELLAR, VICTORY);
        }
    }

    /** 分岐後の敗北は生存時だけ半額を精算し、元の所持金を守る。 */
    @Test void rescueThreshold() {
        for (int hp : new int[] {49, 50}) {
            var rolls = new Rolls();
            var game = game(8, rolls);
            game.changeHp(BigDecimal.valueOf(hp - 100));
            fight(game, CELLAR, VICTORY);
            fight(game, BRIDGE, VICTORY);
            assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(DOCK, FIGHT));
            rolls.lose = true;
            fight(game, GATE, DEFEAT);
            assertEquals(hp == 49 ? 0 : 1, game.getHp());
            assertEquals(hp == 49 ? 100 : 127, game.getPlun());
            assertEquals(49, game.getLastBattleHpLoss());
            assertFalse(game.conquered());
        }
    }

    /** 出発不可のときに挑戦権を失わない。 */
    @Test void noToughness() {
        var game = new GameSession() {
            @Override public BattleStats getBattleStats() { return new BattleStats(20, 10, 0, 75); }
        };
        assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(CELLAR, FIGHT));
        assertFalse(game.dungeonUsed());
    }

    /** 資産到達を精算時に一度だけ判定し、翌日の支払いより先に報酬を受け取る。 */
    @Test void objectiveOnReturn() {
        var game = game(12, new Rolls());
        game.changePlun(BigDecimal.valueOf(500));
        while (game.getDay() < 5) game.nextDay();
        game.changePlun(BigDecimal.valueOf(130));
        int before = game.getPlun();
        fight(game, CELLAR, VICTORY);
        assertEquals(before, game.getPlun());
        game.returnFromDungeon();
        assertEquals(before + 20 + 60, game.getPlun());
        game.nextDay();
        assertEquals(before + 20 + 60 - game.getLastLivingCostPaid(), game.getPlun());
    }

    /** 逃走成功と自主帰還は使用時間だけが異なる。 */
    @Test void escapeAndLeave() {
        for (boolean escape : new boolean[] {false, true}) {
            var game = game(8, new Rolls());
            fight(game, CELLAR, VICTORY);
            if (escape) {
                game.startDungeonBattle(BRIDGE, ESCAPE);
                game.getPendingBattle().advanceTo(100);
                assertEquals(ESCAPED, game.getPendingBattle().outcome());
                game.confirmBattleResult();
            } else game.returnFromDungeon();
            assertEquals(120, game.getPlun());
            assertEquals(escape ? 4 : 6, game.getHours());
            assertEquals(100, game.getHp());
            assertThrows(IllegalStateException.class, game::returnFromDungeon);
            assertThrows(IllegalStateException.class, () -> game.startDungeonBattle(CELLAR, FIGHT));
        }
    }

    /** 荷揚げ場から水門への各精算を比較する。 */
    @Test void dockRewards() {
        var run = DungeonRun.open(new Rolls()).start(CELLAR, 100).resolve(VICTORY, 100, 8)
                .start(DOCK, 100).resolve(VICTORY, 100, 6);
        assertEquals(75, run.leave().cargo());
        var gate = run.start(GATE, 100);
        assertEquals(165, gate.resolve(VICTORY, 100, 4).cargo());
        assertEquals(37, gate.resolve(DEFEAT, 50, 4).cargo());
        assertEquals(75, gate.resolve(DRAW, 100, 4).cargo());
    }

    /** 画面寸法を子要素まで反映する。 */
    private static void layout(Container container) {
        container.doLayout();
        for (var child : container.getComponents()) if (child instanceof Container c) layout(c);
    }

    /** 分岐と専用素材の描画を確認する。 */
    @Test void renderFork() throws Exception {
        var game = game(12, new Rolls());
        fight(game, CELLAR, VICTORY);
        SwingUtilities.invokeAndWait(() -> {
            var map = DungeonDialog.map(game, room -> fail(), () -> fail());
            map.setSize(map.getPreferredSize());
            layout(map);
            var image = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            try { map.printAll(graphics); } finally { graphics.dispose(); }
            try {
                ImageIO.write(image, "png", Path.of("build", "dungeon-preview.png").toFile());
            } catch (java.io.IOException exception) {
                fail(exception);
            }
        });
        assertNotNull(BattleArtwork.image("gate.png"));
        assertNotNull(BattleArtwork.image("mill.png"));
    }
}
