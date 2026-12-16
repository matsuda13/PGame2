package pgame2.battle;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** 描画から独立した、到達時刻順のオートバトル。 */
public final class AutoBattle {
    /** 描画速度に依存しない戦闘時間の上限。 */
    public static final double TIME_LIMIT = 100;
    /** 整数HPの敵を必ず倒せる攻撃力で飽和させ、狂乱の無制限な桁数増加を防ぐ。 */
    private static final BigDecimal ATTACK_LIMIT = BigDecimal.valueOf(Long.MAX_VALUE);
    /** 戦闘の終了理由。回避は戦闘を生成せずセッション側で処理する。 */
    public enum Outcome { ONGOING, VICTORY, DEFEAT, ESCAPED, DRAW }
    /** ログと演出で使用する発生種別。 */
    public enum EventType { ATTACK, REGENERATION, FRENZY, COUNTER, ESCAPE_FAILED, ESCAPE_SUCCEEDED }
    /** 一回の効果と適用直後の両者HP。amountは表示するダメージ・回復量・現在攻撃力。 */
    public record Event(double seconds, boolean playerActs, EventType type, int amount, int playerHp, int enemyHp) { }

    /** 戦闘ごとに独立した両者の状態。 */
    private final FighterState player, enemy;
    /** 開始前に選ばれた戦法。 */
    private final BattleStrategy strategy;
    /** 本番と予測で共有しない攻撃倍率・逃走判定用の乱数。 */
    private final RandomGenerator random;
    /** 最後に処理した経過秒数。終了時には決着時刻となる。 */
    private double elapsed;
    /** 現在の結果。 */
    private Outcome outcome = Outcome.ONGOING;
    /** 一度移行したら戻らない逃走状態。 */
    private boolean escaping;
    /** 確定逃走までに失敗した回数。 */
    private int escapeFailures;

    /** 固定された開始情報から、新しい戦闘を用意する。 */
    public AutoBattle(BattleFighter player, BattleFighter enemy, BattleStrategy strategy, RandomGenerator random) {
        this.strategy = Objects.requireNonNull(strategy);
        this.random = Objects.requireNonNull(random);
        if (strategy == BattleStrategy.ABANDON_PLUN || player.stats().toughness() == 0)
            throw new IllegalArgumentException("戦闘を開始できない戦法またはタフさです");
        this.player = new FighterState(player);
        this.enemy = new FighterState(enemy);
        escaping = strategy == BattleStrategy.ESCAPE;
    }

    /** 指定秒数まで行動し、100秒ちょうどの行動より時間切れを優先する。 */
    public List<Event> advanceTo(double seconds) {
        if (!Double.isFinite(seconds) || seconds < elapsed)
            throw new IllegalArgumentException("経過時間は有限で逆行しない値が必要です");
        List<Event> events = new ArrayList<>();
        if (isFinished()) return events;
        while (!isFinished()) {
            // 100秒内では各行動番号が素早さ以下なので、積はlongの範囲内に収まる。
            boolean playerActs = player.turn * enemy.fighter.stats().speed() <= enemy.turn * player.fighter.stats().speed();
            FighterState actor = playerActs ? player : enemy;
            double at = actor.turn * 100.0 / actor.fighter.stats().speed();
            if (at >= TIME_LIMIT || at > seconds) break;
            elapsed = at;
            act(playerActs, events);
            actor.turn++;
        }
        if (!isFinished()) {
            elapsed = Math.min(seconds, TIME_LIMIT);
            if (seconds >= TIME_LIMIT) outcome = Outcome.DRAW;
        }
        return events;
    }

    /** 逃走移行判定、行動前能力、攻撃または逃走、反撃の順に処理する。 */
    private void act(boolean playerActs, List<Event> events) {
        FighterState actor = playerActs ? player : enemy;
        FighterState target = playerActs ? enemy : player;
        BattleAbilities abilities = actor.fighter.abilities();
        if (playerActs && strategy == BattleStrategy.CAUTIOUS && (long) actor.hp * 100 <= (long) actor.maxHp * 30)
            escaping = true;
        if (abilities.regeneration() > 0) {
            int restored = (int) Math.min(abilities.regeneration(), (long) actor.maxHp - actor.hp);
            actor.hp += restored;
            events.add(new Event(elapsed, playerActs, EventType.REGENERATION, restored, player.hp, enemy.hp));
        }
        if (abilities.frenzy() > 0) {
            actor.attack = actor.attack.multiply(BigDecimal.valueOf(100L + abilities.frenzy()).movePointLeft(2)).min(ATTACK_LIMIT);
            events.add(new Event(elapsed, playerActs, EventType.FRENZY, displayedAttack(playerActs), player.hp, enemy.hp));
        }
        if (playerActs && escaping) {
            if (escapeFailures >= 5 || random.nextInt(100) < player().escapeChanceAgainst(enemy())) {
                outcome = Outcome.ESCAPED;
                events.add(new Event(elapsed, true, EventType.ESCAPE_SUCCEEDED, 0, player.hp, enemy.hp));
            } else {
                escapeFailures++;
                events.add(new Event(elapsed, true, EventType.ESCAPE_FAILED, 0, player.hp, enemy.hp));
            }
            return;
        }
        actor.attacks++;
        int damage = damage(actor, target);
        target.hp = Math.max(0, target.hp - damage);
        events.add(new Event(elapsed, playerActs, EventType.ATTACK, damage, player.hp, enemy.hp));
        if (finishForHp()) return;
        // 0ダメージにも反撃する。反撃を通常攻撃として再帰処理しない。
        int counter = target.fighter.abilities().counter();
        if (counter > 0) {
            actor.hp = Math.max(0, actor.hp - counter);
            events.add(new Event(elapsed, !playerActs, EventType.COUNTER, counter, player.hp, enemy.hp));
            finishForHp();
        }
    }

    /** 全ての軽減・追加・倍率を適用してから、表示ダメージを切り捨てる。 */
    private int damage(FighterState actor, FighterState target) {
        BattleAbilities abilities = actor.fighter.abilities();
        BigDecimal denominator = BigDecimal.valueOf(100L + target.fighter.stats().defense());
        BigDecimal numerator = actor.attack.multiply(BigDecimal.valueOf(100));
        // 通常攻撃の最低1を保持した後、堅牢で0まで軽減する。
        numerator = numerator.max(denominator).subtract(denominator.multiply(BigDecimal.valueOf(target.fighter.abilities().armor())))
                .max(BigDecimal.ZERO);
        if (actor.attacks % 3 == 0)
            numerator = numerator.add(denominator.multiply(BigDecimal.valueOf(abilities.heavyStrike())));
        if (actor.attacks == 1 && abilities.firstStrike() > 0)
            numerator = numerator.multiply(BigDecimal.valueOf(abilities.firstStrike()));
        // 両者とも攻撃ごとに90〜110%を均等抽選する。固定反撃は対象外。
        numerator = numerator.multiply(BigDecimal.valueOf(90 + random.nextInt(21), 2));
        return numerator.divide(denominator, 0, RoundingMode.FLOOR).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
    }

    /** 致死効果の直後に終了し、その後の能力発動を防ぐ。 */
    private boolean finishForHp() {
        if (player.hp == 0) outcome = Outcome.DEFEAT;
        else if (enemy.hp == 0) outcome = Outcome.VICTORY;
        return isFinished();
    }

    /** 処理済み行動数を引いた、表示用の余剰ゲージ。 */
    public double gauge(boolean forPlayer) {
        FighterState state = forPlayer ? player : enemy;
        return Math.max(0, Math.min(100, elapsed * state.fighter.stats().speed() - (state.turn - 1) * 100.0));
    }

    /** 表示時だけ整数化し、狂乱の複利計算には丸め前の値を使う。 */
    public int displayedAttack(boolean forPlayer) {
        return (forPlayer ? player : enemy).attack.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
    }

    public BattleStats player() { return player.fighter.stats(); }
    public BattleStats enemy() { return enemy.fighter.stats(); }
    public BattleFighter playerFighter() { return player.fighter; }
    public BattleFighter enemyFighter() { return enemy.fighter; }
    public int playerHp() { return player.hp; }
    public int enemyHp() { return enemy.hp; }
    public int playerMaxHp() { return player.maxHp; }
    public int enemyMaxHp() { return enemy.maxHp; }
    public double elapsed() { return elapsed; }
    public Outcome outcome() { return outcome; }
    public boolean isFinished() { return outcome != Outcome.ONGOING; }
    public boolean playerWon() { return outcome == Outcome.VICTORY; }
    public boolean isEscaping() { return escaping; }

    /** 戦闘参加者の可変値は戦闘インスタンス内だけに閉じ込める。 */
    private static final class FighterState {
        /** 開始情報と回復上限。 */
        private final BattleFighter fighter;
        private final int maxHp;
        /** 現在HPと小数を保持する攻撃力。 */
        private int hp;
        private BigDecimal attack;
        /** 次の行動番号と、強撃判定専用の攻撃回数。 */
        private long turn = 1, attacks;

        /** 初期HPを固定し、毎回新しい状態を生成する。 */
        FighterState(BattleFighter fighter) {
            this.fighter = Objects.requireNonNull(fighter);
            hp = maxHp = fighter.maxBattleHp();
            attack = BigDecimal.valueOf(fighter.stats().attack());
        }
    }
}
