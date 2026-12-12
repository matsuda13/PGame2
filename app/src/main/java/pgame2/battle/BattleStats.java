package pgame2.battle;

/** 戦闘の基本能力。素早さは毎秒のゲージ増加量。 */
public record BattleStats(int attack, int defense, int toughness, int speed) {
    /** 主人公の初期能力。敵の能力は敵マスタで独立して定義する。 */
    public static final BattleStats INITIAL = new BattleStats(20, 10, 10, 75);

    /** 停滞する戦闘や不正な軽減計算を防ぐ。 */
    public BattleStats {
        if (attack < 0 || defense < 0 || toughness < 0 || speed <= 0)
            throw new IllegalArgumentException("攻撃・防御・タフさは0以上、素早さは1以上が必要です");
    }

    /** 素早さの差を逃走成功率とし、1〜100%の範囲に収める。 */
    public int escapeChanceAgainst(BattleStats target) {
        return (int) Math.max(1, Math.min(100, (long) speed - target.speed));
    }
}
