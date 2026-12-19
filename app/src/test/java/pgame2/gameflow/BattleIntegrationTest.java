package pgame2.gameflow;

import java.math.BigDecimal;
import java.util.Random;
import org.junit.jupiter.api.Test;
import pgame2.battle.BattlePrediction;
import pgame2.battle.BattleStrategy;
import pgame2.item.Item;
import static org.junit.jupiter.api.Assertions.*;

class BattleIntegrationTest {
    /** 採取とトカゲ戦士への遭遇を固定する。 */
    private Random gathering() {
        return new Random() { @Override public int nextInt(int bound) { return bound - 1; } };
    }

    /** 遭遇と敵抽選を固定する。 */
    private GameSession game() {
        return new GameSession(new Random() { @Override public int nextInt(int bound) { return 0; } }, gathering());
    }

    /** 労働後HPで戦闘を開始し、敗北と死亡を区別して結果を一度だけ反映する。 */
    @Test void defeatUsesPostWorkHpAndAppliesOnce() {
        for (int startingHp : new int[] {90, 89}) {
            // 同速の先攻・後攻にそれぞれ最小・最大倍率を割り当て、敗北を再現する。
            var game = new GameSession(new Random() {
                private int attacks;
                @Override public int nextInt(int bound) {
                    return bound == 21 && attacks++ % 2 == 1 ? 20 : 0;
                }
            }, gathering());
            game.changeHp(BigDecimal.valueOf(startingHp - 100));
            game.work(game.getDailyWork().getFirst());
            int battleStartHp = startingHp - 40;
            assertEquals(battleStartHp, game.getPendingEncounter().player().normalHp());
            assertThrows(IllegalStateException.class, game::nextDay);
            assertThrows(IllegalStateException.class, () -> game.execute(GameSession.Action.REST));
            assertThrows(IllegalStateException.class, game::confirmBattleResult);
            game.chooseBattleStrategy(BattleStrategy.FIGHT);
            assertThrows(IllegalStateException.class, () -> game.chooseBattleStrategy(BattleStrategy.ABANDON_PLUN));
            assertEquals(200, game.getPendingBattle().playerHp());
            game.getPendingBattle().advanceTo(100);
            assertEquals(pgame2.battle.AutoBattle.Outcome.DEFEAT, game.getPendingBattle().outcome());
            assertEquals(battleStartHp, game.getHp());
            game.confirmBattleResult();
            assertEquals(startingHp == 90 ? 1 : 0, game.getHp());
            assertEquals(startingHp == 89, game.isGameOver());
            assertFalse(game.hasPendingEncounter());
            assertThrows(IllegalStateException.class, game::confirmBattleResult);
        }
    }

    /** 奇数と所持0でも回避でき、HPを失わず戦闘を生成しない。 */
    @Test void abandonmentRoundsRemainingMoneyAndAllowsZero() {
        for (int money : new int[] {131, 0}) {
            var game = game();
            game.work(game.getDailyWork().getFirst());
            game.changePlun(BigDecimal.valueOf(money - game.getPlun()));
            game.chooseBattleStrategy(BattleStrategy.ABANDON_PLUN);
            assertEquals(money / 2, game.getPlun());
            assertEquals(60, game.getHp());
            assertEquals(0, game.getLastBattleHpLoss());
            assertNull(game.getPendingBattle());
            assertFalse(game.hasPendingEncounter());
            assertThrows(IllegalStateException.class, () -> game.chooseBattleStrategy(BattleStrategy.ABANDON_PLUN));
        }
    }

    /** 放棄を成長する貯金箱の累積消費に含めない。 */
    @Test void abandonmentDoesNotGrowSpendingBonus() {
        var game = game();
        game.changePlun(BigDecimal.valueOf(10000));
        // 固定抽選の行商在庫を購入し、貯金箱が出る来訪まで進める。
        while (!game.shopItems(true).contains(Item.GROWING_BANK)) {
            for (Item item : game.shopItems(true)) game.purchase(item);
            do { game.nextDay(); } while (!game.isTravelerDay());
        }
        game.purchase(Item.GROWING_BANK);
        var work = game.getDailyWork().getFirst();
        game.work(work);
        int reward = game.previewWork(work).reward();
        game.chooseBattleStrategy(BattleStrategy.ABANDON_PLUN);
        assertEquals(reward, game.previewWork(work).reward());
    }

    /** 予測はセッションの資源・遭遇・本番乱数を変更しない。 */
    @Test void predictionLeavesSessionAndActualBattleUnchanged() {
        var predicted = game();
        var control = game();
        predicted.work(predicted.getDailyWork().getFirst());
        control.work(control.getDailyWork().getFirst());
        var encounter = predicted.getPendingEncounter();
        for (var strategy : BattleStrategy.values()) BattlePrediction.simulate(encounter, strategy);
        assertSame(encounter, predicted.getPendingEncounter());
        assertEquals(control.getHp(), predicted.getHp());
        assertEquals(control.getPlun(), predicted.getPlun());
        assertEquals(control.getHours(), predicted.getHours());
        predicted.chooseBattleStrategy(BattleStrategy.ESCAPE);
        control.chooseBattleStrategy(BattleStrategy.ESCAPE);
        assertEquals(control.getPendingBattle().advanceTo(100), predicted.getPendingBattle().advanceTo(100));
    }
}
