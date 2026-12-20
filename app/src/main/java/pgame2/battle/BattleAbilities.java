package pgame2.battle;

import java.util.ArrayList;

/** 主人公と敵で共有する特殊能力量。0は未所持を表す。 */
public record BattleAbilities(int armor, int regeneration, int heavyStrike,
                              int frenzy, int firstStrike, int counter) {
    /** 特殊能力を持たない状態。 */
    public static final BattleAbilities NONE = new BattleAbilities(0, 0, 0, 0, 0, 0);

    public BattleAbilities {
        if (armor < 0 || regeneration < 0 || heavyStrike < 0 || frenzy < 0 || firstStrike < 0 || counter < 0)
            throw new IllegalArgumentException("特殊能力量は0以上が必要です");
    }

    /** 同じ能力の既存量と獲得量を加算する。 */
    public BattleAbilities plus(BattleAbilities other) {
        return new BattleAbilities(Math.addExact(armor, other.armor), Math.addExact(regeneration, other.regeneration),
                Math.addExact(heavyStrike, other.heavyStrike), Math.addExact(frenzy, other.frenzy),
                Math.addExact(firstStrike, other.firstStrike), Math.addExact(counter, other.counter));
    }

    /** 戦闘前と戦闘中に共通の能力一覧を表示する。 */
    public String description() {
        var entries = new ArrayList<String>();
        String[] names = {"堅牢", "再生", "強撃", "狂乱", "初撃", "反撃"};
        int[] amounts = {armor, regeneration, heavyStrike, frenzy, firstStrike, counter};
        for (int i = 0; i < names.length; i++) if (amounts[i] > 0) entries.add(names[i] + " " + amounts[i]);
        return entries.isEmpty() ? "なし" : String.join(" / ", entries);
    }
}
