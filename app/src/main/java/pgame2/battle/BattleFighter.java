package pgame2.battle;

import java.util.Objects;

/** 遭遇時に固定する戦闘参加者。通常HPは戦闘中に変更しない。 */
public record BattleFighter(String name, int normalHp, BattleStats stats, BattleAbilities abilities) {
    public BattleFighter {
        Objects.requireNonNull(name);
        Objects.requireNonNull(stats);
        Objects.requireNonNull(abilities);
        if (normalHp <= 0) throw new IllegalArgumentException("開始時の通常HPは1以上が必要です");
    }

    /** 表示する初期戦闘HPを、倍率の端数を保持したまま算出する。 */
    public int maxBattleHp() {
        return Math.toIntExact((long) normalHp * (10L + stats.toughness()) / 10);
    }

    /** 通常HPの最終値を切り捨て、開始時点の健康状態による死亡回避を適用する。 */
    public int normalHpAfter(int remainingBattleHp, int normalMaxHp) {
        if (remainingBattleHp < 0 || remainingBattleHp > maxBattleHp())
            throw new IllegalArgumentException("戦闘HPが範囲外です");
        long denominator = 10L + stats.toughness();
        long numerator = (long) (maxBattleHp() - remainingBattleHp) * 10;
        // floor(開始HP - 損失 / 倍率)を整数の除算で正確に求める。
        long after = normalHp - (numerator + denominator - 1) / denominator;
        int minimum = (long) normalHp * 2 >= normalMaxHp ? 1 : 0;
        return (int) Math.max(minimum, after);
    }
}
