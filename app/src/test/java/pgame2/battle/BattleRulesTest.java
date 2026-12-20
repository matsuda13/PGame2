package pgame2.battle;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BattleRulesTest {
    /** 通常HP計算用の参加者を作る。 */
    private BattleFighter fighter(int hp, int toughness) {
        return new BattleFighter("主人公", hp, new BattleStats(20, 10, toughness, 75), BattleAbilities.NONE);
    }

    /** 通常HPが異なっても戦闘内容は同じで、次戦の開始時には全快する。 */
    @Test void battleHpDependsOnlyOnToughnessUnlessOverridden() {
        var enemy = new BattleFighter("敵", 1, BattleStats.INITIAL, BattleAbilities.NONE, 168);
        var full = new AutoBattle(fighter(100, 10), enemy, BattleStrategy.FIGHT, new Random(42));
        var low = new AutoBattle(fighter(1, 10), enemy, BattleStrategy.FIGHT, new Random(42));
        assertEquals(200, low.playerHp());
        assertEquals(168, low.enemyHp());
        assertEquals(full.advanceTo(100), low.advanceTo(100));
        assertEquals(110, fighter(51, 1).maxBattleHp());
        assertEquals(200, new AutoBattle(low.playerFighter(), enemy, BattleStrategy.FIGHT, new Random(42)).playerHp());
    }

    /** 瀕死で生還しても通常HPは維持し、敗北時だけ最終値を切り捨てる。 */
    @Test void onlyDefeatCostsNormalHp() {
        assertEquals(1, fighter(1, 10).normalHpAfter(1, 100));
        assertEquals(80, fighter(80, 50).normalHpAfter(1, 101));
        assertEquals(29, fighter(80, 50).normalHpAfter(0, 101));
    }

    /** 死亡回避は可変最大HPの50%以上に適用し、49%では死亡する。 */
    @Test void survivalUsesSnapshotMaxHpBoundary() {
        assertEquals(1, fighter(50, 10).normalHpAfter(0, 100));
        assertEquals(0, fighter(49, 10).normalHpAfter(0, 100));
        assertEquals(0, fighter(50, 10).normalHpAfter(0, 101));
        assertEquals(1, fighter(51, 10).normalHpAfter(0, 101));
        assertEquals(50, fighter(100, 10).normalHpAfter(0, 100));
    }

    /** タフさ0は回避だけを許可する。 */
    @Test void zeroToughnessAllowsOnlyAvoidance() {
        var encounter = new BattleEncounter(fighter(100, 0), 100, EnemyCatalog.ALL.getFirst());
        assertTrue(encounter.canChoose(BattleStrategy.ABANDON_PLUN));
        for (var strategy : new BattleStrategy[] {BattleStrategy.FIGHT, BattleStrategy.CAUTIOUS, BattleStrategy.ESCAPE}) {
            assertFalse(encounter.canChoose(strategy));
            assertThrows(IllegalArgumentException.class, () -> encounter.start(strategy, new Random(1)));
        }
    }

    /** 能力量は倍率の能力も含めて加算する。 */
    @Test void abilityAmountsAccumulate() {
        assertEquals(new BattleAbilities(3, 3, 3, 3, 3, 3),
                new BattleAbilities(1, 1, 1, 1, 1, 1).plus(new BattleAbilities(2, 2, 2, 2, 2, 2)));
    }

    /** 全7種類の基準値と危険度0の除外を検証する。 */
    @Test void catalogMatchesDesignAndUsesUniformIndexSelection() {
        int[] hp = {200, 180, 180, 160, 180, 180, 180};
        for (int i = 0; i < 7; i++) {
            int index = i;
            var enemy = EnemyCatalog.draw(1, new Random() {
                @Override public int nextInt(int bound) { assertEquals(7, bound); return index; }
            });
            assertSame(EnemyCatalog.ALL.get(i), enemy);
            assertEquals(hp[i], enemy.fighter().maxBattleHp());
            assertEquals(1, enemy.danger());
        }
        assertThrows(IllegalArgumentException.class, () -> EnemyCatalog.draw(0, new Random()));
    }

    /** 表情の境界値は丸めた表示値ではなく平均損失割合で判定する。 */
    @Test void predictionExpressionBoundaries() {
        assertEquals(BattlePrediction.Expression.RELAXED, BattlePrediction.expressionFor(0.25));
        assertEquals(BattlePrediction.Expression.SWEATING, BattlePrediction.expressionFor(0.25001));
        assertEquals(BattlePrediction.Expression.SWEATING, BattlePrediction.expressionFor(0.75));
        assertEquals(BattlePrediction.Expression.TREMBLING, BattlePrediction.expressionFor(0.75001));
    }

    /** 予測を何度実行しても開始情報と本番結果は変わらない。 */
    @Test void predictionUsesFreshStateAndIndependentRandomness() {
        var encounter = new BattleEncounter(fighter(75, 10), 100, EnemyCatalog.ALL.getFirst());
        var before = encounter.start(BattleStrategy.ESCAPE, new Random(42));
        var prediction = BattlePrediction.simulate(encounter, BattleStrategy.ESCAPE);
        assertEquals(prediction, BattlePrediction.simulate(encounter, BattleStrategy.ESCAPE));
        var after = encounter.start(BattleStrategy.ESCAPE, new Random(42));
        assertEquals(before.advanceTo(100), after.advanceTo(100));
        assertEquals(75, encounter.player().normalHp());
        assertEquals(0, BattlePrediction.simulate(encounter, BattleStrategy.ABANDON_PLUN).averageLossRatio());
        assertTrue(prediction.averageLossRatio() < BattlePrediction.simulate(encounter, BattleStrategy.FIGHT).averageLossRatio());
    }
}
