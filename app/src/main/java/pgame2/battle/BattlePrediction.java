package pgame2.battle;

import java.util.Random;

/** 本番の状態・乱数を消費せずに、同じ戦闘処理を100回実行する。 */
public record BattlePrediction(double averageLossRatio, Expression expression) {
    /** 後からイラストを対応付ける予測表情。 */
    public enum Expression {
        RELAXED("余裕そう"), SWEATING("冷や汗"), TREMBLING("青ざめてプルプル");
        /** イラスト未実装時に枠内へ表示する表情名。 */
        private final String title;
        Expression(String title) { this.title = title; }
        @Override public String toString() { return title; }
    }

    /** 25%・75%ちょうどをそれぞれ下側の段階に含める。 */
    public static Expression expressionFor(double ratio) {
        return ratio <= 0.25 ? Expression.RELAXED : ratio <= 0.75 ? Expression.SWEATING : Expression.TREMBLING;
    }

    /** 同じ条件の再選択で予測が揺れないよう、予測専用の固定seedを使う。 */
    public static BattlePrediction simulate(BattleEncounter encounter, BattleStrategy strategy) {
        if (!encounter.canChoose(strategy)) throw new IllegalArgumentException("選択できない戦法です");
        if (strategy == BattleStrategy.ABANDON_PLUN) return new BattlePrediction(0, Expression.RELAXED);
        long totalLoss = 0;
        for (int i = 0; i < 100; i++) {
            AutoBattle battle = encounter.start(strategy, new Random(7189L + i));
            battle.advanceTo(AutoBattle.TIME_LIMIT);
            totalLoss += battle.playerMaxHp() - battle.playerHp();
        }
        double average = totalLoss / (100.0 * encounter.player().maxBattleHp());
        return new BattlePrediction(average, expressionFor(average));
    }
}
