package pgame2.battle;

import java.util.Objects;

/** 遭遇時に固定する戦闘参加者。通常HPは戦闘中に変更しない。 */
public record BattleFighter(String name, int normalHp, BattleStats stats, BattleAbilities abilities,
                            int battleHpOverride) {
    /** 個別指定がない参加者はタフさから最大戦闘HPを決める。 */
    public BattleFighter(String name, int normalHp, BattleStats stats, BattleAbilities abilities) {
        this(name, normalHp, stats, abilities, 0);
    }

    public BattleFighter {
        if (battleHpOverride < 0) throw new IllegalArgumentException("戦闘HPの個別指定は0以上が必要です");
        Objects.requireNonNull(name);
        Objects.requireNonNull(stats);
        Objects.requireNonNull(abilities);
        if (normalHp <= 0) throw new IllegalArgumentException("開始時の通常HPは1以上が必要です");
    }

    /** 毎戦全快する。敵の個別指定が0なら両者共通の基本式を使う。 */
    public int maxBattleHp() {
        return battleHpOverride > 0 ? battleHpOverride : Math.toIntExact(100L + 10L * stats.toughness());
    }

    /** 戦闘HPが0の敗北時だけ、開始時の通常最大HPの半分を失う。 */
    public int normalHpAfter(int remainingBattleHp, int normalMaxHp) {
        if (remainingBattleHp < 0 || remainingBattleHp > maxBattleHp() || normalMaxHp < normalHp)
            throw new IllegalArgumentException("HPが範囲外です");
        if (remainingBattleHp > 0) return normalHp;
        // 2倍した値で生存条件を判定し、奇数の最大HPでも最終値だけを切り捨てる。
        long twiceAfter = 2L * normalHp - normalMaxHp;
        return twiceAfter < 0 ? 0 : Math.max(1, (int) (twiceAfter / 2));
    }
}
