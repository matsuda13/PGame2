package pgame2.battle.simulator;

import java.util.*;
import pgame2.battle.*;
import pgame2.gameflow.GameSession;

/** 調整画面の入力と本体の戦闘処理を接続する。戦闘式はここに複製しない。 */
public final class BattleSimulator {
    private BattleSimulator() { }

    /** JSON出力用の順序付きオブジェクトを作る。 */
    static Map<String, Object> object(Object... pairs) {
        var result = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
        return result;
    }

    /** Javaのマスタから初期値・敵・戦法を取得する。 */
    public static Map<String, Object> metadata() {
        var strategies = new LinkedHashMap<String, Object>();
        for (var strategy : BattleStrategy.values()) strategies.put(strategy.name(), strategy.toString());
        return object("base", fighterData(new BattleFighter("主人公", GameSession.MAX_HP,
                BattleStats.INITIAL, BattleAbilities.NONE)), "presets",
                EnemyCatalog.ALL.stream().map(e -> fighterData(e.fighter())).toList(), "strategies", strategies);
    }

    /** 入力画面へ戦闘参加者を展開する。 */
    private static Map<String, Object> fighterData(BattleFighter f) {
        var s = f.stats(); var a = f.abilities();
        return object("name", f.name(), "battleHpOverride", f.battleHpOverride(), "normalHp", f.normalHp(), "maxHp", f.normalHp(),
                "attack", s.attack(), "defense", s.defense(), "toughness", s.toughness(), "speed", s.speed(),
                "armor", a.armor(), "regeneration", a.regeneration(), "heavyStrike", a.heavyStrike(),
                "frenzy", a.frenzy(), "firstStrike", a.firstStrike(), "counter", a.counter());
    }

    /** 入力値から本番と同じ参加者を作り、HP上限も検証する。 */
    private static BattleFighter fighter(Map<String, String> data, String side) {
        String name = data.get(side + ".name");
        if (name == null || name.isBlank() || name.length() > 50)
            throw new IllegalArgumentException("名前は1〜50文字で入力してください。");
        boolean enemy = side.equals("enemy");
        int hp = enemy ? GameSession.MAX_HP : integer(data, "player.normalHp", 1, Integer.MAX_VALUE);
        if (!enemy && hp > integer(data, "player.maxHp", 1, Integer.MAX_VALUE))
            throw new IllegalArgumentException("通常HPは通常最大HP以下にしてください。");
        int override = enemy && data.containsKey("enemy.battleHpOverride")
                ? number(data, side, "battleHpOverride") : 0;
        var f = new BattleFighter(name, hp, new BattleStats(number(data, side, "attack"), number(data, side, "defense"),
                number(data, side, "toughness"), number(data, side, "speed")),
                new BattleAbilities(number(data, side, "armor"), number(data, side, "regeneration"),
                        number(data, side, "heavyStrike"), number(data, side, "frenzy"),
                        number(data, side, "firstStrike"), number(data, side, "counter")), override);
        try { f.maxBattleHp(); }
        catch (ArithmeticException ex) { throw new IllegalArgumentException("戦闘HPが整数上限を超えています。", ex); }
        return f;
    }

    /** 能力入力を非負整数として読む。 */
    private static int number(Map<String, String> data, String side, String key) {
        return integer(data, side + "." + key, 0, Integer.MAX_VALUE);
    }

    /** 欠落・小数・範囲外の入力を拒否する。 */
    private static int integer(Map<String, String> data, String key, int min, int max) {
        try {
            int value = Integer.parseInt(data.get(key));
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(key + "は" + min + "〜" + max + "の整数が必要です。", ex);
        }
        throw new IllegalArgumentException(key + "は" + min + "〜" + max + "の整数が必要です。");
    }

    /** 入力途中のHP・間隔・逃走率を本体から求める。 */
    public static Map<String, Object> preview(Map<String, String> data) {
        var p = fighter(data, "player"); var e = fighter(data, "enemy");
        var encounter = new BattleEncounter(p, integer(data, "player.maxHp", 1, Integer.MAX_VALUE),
                new EnemyCatalog.Enemy(1, e, "", ""));
        return object("hpAfterDefeat", p.normalHpAfter(0, encounter.normalMaxHp()),
                "playerHp", p.maxBattleHp(), "enemyHp", e.maxBattleHp(),
                "playerInterval", 100.0 / p.stats().speed(), "enemyInterval", 100.0 / e.stats().speed(),
                "chance", p.stats().escapeChanceAgainst(e.stats()), "strategies",
                Arrays.stream(BattleStrategy.values()).filter(encounter::canChoose).map(Enum::name).toList());
    }

    /** 小分けした試行を本体で実行する。各呼び出しの状態・乱数は独立する。 */
    public static Map<String, Object> simulate(Map<String, String> data) {
        var p = fighter(data, "player"); var e = fighter(data, "enemy");
        int maxHp = integer(data, "player.maxHp", 1, Integer.MAX_VALUE);
        int runs = integer(data, "runs", 1, 1000);
        int seed = integer(data, "seed", 0, Integer.MAX_VALUE);
        int plun = integer(data, "plun", 0, Integer.MAX_VALUE);
        int start = integer(data, "start", 0, runs - 1);
        int count = integer(data, "count", 1, Math.min(10, runs - start));
        var strategy = BattleStrategy.valueOf(data.getOrDefault("strategy", ""));
        var encounter = new BattleEncounter(p, maxHp, new EnemyCatalog.Enemy(1, e, "", ""));
        if (!encounter.canChoose(strategy)) throw new IllegalArgumentException("タフさ0ではプルン放棄だけ選択できます。");
        if (strategy != BattleStrategy.ABANDON_PLUN && ((long) p.stats().speed() + e.stats().speed()) * runs > 1_000_000)
            throw new IllegalArgumentException("処理量が大きすぎます。素早さまたは試行回数を下げてください。");
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = start; i < start + count; i++) {
            long trialSeed = (long) seed + i;
            int playerHp = p.maxBattleHp(), enemyHp = e.maxBattleHp(), attempts = 0;
            double seconds = 0;
            String outcome = "AVOIDED";
            var events = new ArrayList<Map<String, Object>>();
            if (strategy != BattleStrategy.ABANDON_PLUN) {
                var battle = encounter.start(strategy, new Random(trialSeed));
                for (var event : battle.advanceTo(AutoBattle.TIME_LIMIT)) {
                    if (event.type() == AutoBattle.EventType.ESCAPE_FAILED || event.type() == AutoBattle.EventType.ESCAPE_SUCCEEDED) attempts++;
                    if (i == 0) events.add(object("seconds", event.seconds(), "playerActs", event.playerActs(),
                            "type", event.type().name(), "amount", event.amount(), "playerHp", event.playerHp(), "enemyHp", event.enemyHp()));
                }
                playerHp = battle.playerHp(); enemyHp = battle.enemyHp(); seconds = battle.elapsed(); outcome = battle.outcome().name();
            }
            int hpAfter = strategy == BattleStrategy.ABANDON_PLUN ? p.normalHp() : p.normalHpAfter(playerHp, maxHp);
            rows.add(object("seed", trialSeed, "outcome", outcome, "seconds", seconds, "playerHp", playerHp,
                    "enemyHp", enemyHp, "playerMax", p.maxBattleHp(), "enemyMax", e.maxBattleHp(),
                    "hpAfter", hpAfter, "hpLoss", p.normalHp() - hpAfter,
                    "lossRatio", (p.maxBattleHp() - playerHp) / (double) p.maxBattleHp(),
                    "plunAfter", strategy == BattleStrategy.ABANDON_PLUN ? BattleStrategy.plunAfterAvoidance(plun) : plun,
                    "escapeAttempts", attempts, "events", events));
        }
        return object("rows", rows);
    }
}
