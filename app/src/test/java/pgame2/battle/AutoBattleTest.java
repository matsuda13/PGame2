package pgame2.battle;

import java.util.ArrayList;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static pgame2.battle.AutoBattle.EventType.*;
import static pgame2.battle.AutoBattle.Outcome.*;

class AutoBattleTest {
    /** 通常HP100の参加者を作る。 */
    private BattleFighter fighter(int attack, int defense, int toughness, int speed, BattleAbilities abilities) {
        return new BattleFighter("テスト", 100, new BattleStats(attack, defense, toughness, speed), abilities);
    }
    /** 戦闘用の独立した乱数を用意する。 */
    private AutoBattle fight(BattleFighter player, BattleFighter enemy) {
        return new AutoBattle(player, enemy, BattleStrategy.FIGHT, new Random() { @Override public int nextInt(int bound) { assertEquals(21, bound); return 10; } });
    }
    /** 逃走失敗を再現する。 */
    private Random failure() {
        return new Random() { @Override public int nextInt(int bound) { return bound == 21 ? 10 : 99; } };
    }

    /** 同時刻の両者が別々に抽選し、反撃は倍率を消費しない。 */
    @Test void attackRollsIncludeBothEndpointsAndExcludeCounters() {
        var f = fighter(20, 10, 10, 75, new BattleAbilities(0, 0, 0, 0, 0, 7));
        var rolls = new java.util.ArrayDeque<>(java.util.List.of(0, 20, 10, 1));
        var battle = new AutoBattle(f, f, BattleStrategy.FIGHT, new Random() {
            @Override public int nextInt(int bound) { assertEquals(21, bound); return rolls.remove(); }
        });
        assertEquals(java.util.List.of(16, 7, 20, 7, 18, 7, 16, 7),
                battle.advanceTo(3).stream().map(AutoBattle.Event::amount).toList());
    }

    /** 初撃と強撃にも合算後に倍率を掛け、途中の小数を保持する。 */
    @Test void varianceAppliesAfterAbilities() {
        var p = fighter(20, 0, 10, 100, new BattleAbilities(0, 0, 10, 0, 2, 0));
        var e = fighter(1, 10, 10, 1, new BattleAbilities(2, 0, 0, 0, 0, 0));
        var battle = new AutoBattle(p, e, BattleStrategy.FIGHT, new Random() {
            @Override public int nextInt(int bound) { return bound - 1; }
        });
        assertEquals(java.util.List.of(35, 17, 28),
                battle.advanceTo(3).stream().map(AutoBattle.Event::amount).toList());
    }

    /** 新初期能力では同時刻に主人公が先行し、致死攻撃後は行動しない。 */
    @Test void initialBattleFinishesAt16Seconds() {
        var fighter = new BattleFighter("テスト", 100, BattleStats.INITIAL, BattleAbilities.NONE);
        var battle = fight(fighter, fighter);
        assertTrue(battle.advanceTo(1.3).isEmpty());
        var events = battle.advanceTo(100);
        assertEquals(23, events.size());
        assertTrue(events.getFirst().playerActs());
        assertFalse(events.get(1).playerActs());
        assertEquals(16, battle.elapsed());
        assertEquals(2, battle.playerHp());
        assertEquals(VICTORY, battle.outcome());
        assertTrue(battle.advanceTo(200).isEmpty());
    }

    /** 描画間隔が異なっても能力・逃走を含む全イベントが一致する。 */
    @Test void renderingFrequencyDoesNotChangeBattle() {
        var player = fighter(10, 10, 10, 250, new BattleAbilities(1, 2, 3, 2, 2, 2));
        var enemy = fighter(10, 10, 10, 150, new BattleAbilities(1, 2, 3, 2, 2, 2));
        var slow = new AutoBattle(player, enemy, BattleStrategy.CAUTIOUS, new Random(12));
        var smooth = new AutoBattle(player, enemy, BattleStrategy.CAUTIOUS, new Random(12));
        var expected = slow.advanceTo(100);
        var actual = new ArrayList<AutoBattle.Event>();
        for (int frame = 0; frame <= 6000; frame++) actual.addAll(smooth.advanceTo(frame / 60.0));
        assertEquals(expected, actual);
        assertEquals(slow.playerHp(), smooth.playerHp());
        assertEquals(slow.outcome(), smooth.outcome());
        assertEquals(slow.elapsed(), smooth.elapsed());
    }

    /** 余剰ゲージと同時刻の主人公優先を維持する。 */
    @Test void gaugeRemainderAndExactTie() {
        var battle = fight(fighter(1, 0, 10, 250, BattleAbilities.NONE), fighter(1, 0, 10, 150, BattleAbilities.NONE));
        battle.advanceTo(0.5);
        assertEquals(25, battle.gauge(true), 1e-9);
        assertEquals(75, battle.gauge(false), 1e-9);
        var events = battle.advanceTo(2);
        assertTrue(events.get(events.size() - 2).playerActs());
        assertFalse(events.getLast().playerActs());
        assertEquals(2, events.getLast().seconds());
        assertEquals(0, battle.gauge(true), 1e-9);
    }

    /** 100秒ちょうどの攻撃を実行せず、停滞時も確実に引き分ける。 */
    @Test void timeLimitPrecedesAction() {
        var battle = fight(fighter(999, 0, 10, 1, BattleAbilities.NONE), fighter(999, 0, 10, 1, BattleAbilities.NONE));
        assertTrue(battle.advanceTo(1000).isEmpty());
        assertEquals(DRAW, battle.outcome());
        assertEquals(100, battle.elapsed());
        assertEquals(200, battle.playerHp());
    }

    /** 初撃の倍率まで適用してから丸め、強撃は3回目の攻撃だけに加える。 */
    @Test void firstStrikeAndHeavyStrikeRoundOnlyFinalDamage() {
        var battle = fight(fighter(20, 0, 10, 100, new BattleAbilities(0, 0, 3, 0, 2, 0)),
                fighter(1, 10, 10, 1, new BattleAbilities(2, 0, 0, 0, 0, 0)));
        var events = battle.advanceTo(3);
        assertEquals(java.util.List.of(32, 16, 19), events.stream().map(AutoBattle.Event::amount).toList());
    }

    /** 強撃の固定分は防御・堅牢を無視し、通常攻撃は0まで軽減される。 */
    @Test void heavyStrikeBypassesDefenseAndArmor() {
        var battle = fight(fighter(1, 0, 10, 100, new BattleAbilities(0, 0, 3, 0, 0, 0)),
                fighter(1, 999, 10, 1, new BattleAbilities(99, 0, 0, 0, 0, 0)));
        assertEquals(java.util.List.of(0, 0, 3), battle.advanceTo(3).stream().map(AutoBattle.Event::amount).toList());
    }

    /** 狂乱は行動前から有効で、表示上の整数を次回の計算に使わない。 */
    @Test void frenzyCompoundsWithoutIntermediateFloor() {
        var battle = fight(fighter(14, 0, 10, 100, new BattleAbilities(0, 0, 0, 2, 0, 0)),
                fighter(1, 0, 10, 1, BattleAbilities.NONE));
        var damage = battle.advanceTo(4).stream().filter(e -> e.type() == ATTACK).map(AutoBattle.Event::amount).toList();
        assertEquals(java.util.List.of(14, 14, 14, 15), damage);
    }

    /** 0ダメージでも反撃するが、連鎖せず致死攻撃時にも発動しない。 */
    @Test void counterDoesNotChainOrTriggerAfterDeath() {
        var battle = fight(fighter(1, 0, 10, 100, new BattleAbilities(0, 0, 0, 0, 0, 3)),
                fighter(1, 0, 10, 1, new BattleAbilities(10, 0, 0, 0, 0, 2)));
        var events = battle.advanceTo(1);
        assertEquals(2, events.size());
        assertEquals(0, events.getFirst().amount());
        assertEquals(COUNTER, events.getLast().type());
        assertEquals(198, battle.playerHp());
        var lethal = fight(fighter(1000, 0, 10, 100, BattleAbilities.NONE),
                fighter(1, 0, 10, 1, new BattleAbilities(0, 0, 0, 0, 0, 1000)));
        assertEquals(1, lethal.advanceTo(100).size());
        assertEquals(VICTORY, lethal.outcome());
    }

    /** 再生前に逃走を決め、回復しても攻撃へ戻らず6回目で成功する。 */
    @Test void cautiousEscapeIsPermanentAndGuaranteed() {
        var battle = new AutoBattle(fighter(1, 0, 10, 100, new BattleAbilities(0, 190, 99, 2, 0, 0)),
                fighter(140, 0, 10, 150, BattleAbilities.NONE), BattleStrategy.CAUTIOUS, failure());
        var first = battle.advanceTo(1);
        assertTrue(battle.isEscaping());
        assertEquals(200, battle.playerHp());
        assertTrue(first.stream().anyMatch(e -> e.type() == ESCAPE_FAILED));
        assertTrue(first.stream().noneMatch(e -> e.playerActs() && e.type() == ATTACK));
        var safe = new AutoBattle(fighter(1, 0, 10, 100, new BattleAbilities(0, 2, 99, 2, 0, 0)),
                fighter(1, 0, 10, 100, BattleAbilities.NONE), BattleStrategy.ESCAPE, failure());
        var events = safe.advanceTo(100);
        assertEquals(5, events.stream().filter(e -> e.type() == ESCAPE_FAILED).count());
        assertEquals(ESCAPED, safe.outcome());
        assertEquals(6, safe.elapsed());
        assertTrue(events.stream().noneMatch(e -> e.playerActs() && e.type() == ATTACK));
        assertEquals(200, safe.playerHp());
    }

    /** 逃走中の反撃で勝利でき、保証に達する前の敗北も可能。 */
    @Test void escapeCanEndInCounterVictoryOrDefeat() {
        var player = fighter(1, 0, 10, 50, new BattleAbilities(0, 0, 0, 0, 0, 500));
        var victory = new AutoBattle(player, fighter(1, 0, 10, 100, BattleAbilities.NONE), BattleStrategy.ESCAPE, failure());
        victory.advanceTo(100);
        assertEquals(VICTORY, victory.outcome());
        var defeat = new AutoBattle(player, fighter(500, 0, 10, 100, BattleAbilities.NONE), BattleStrategy.ESCAPE, failure());
        defeat.advanceTo(100);
        assertEquals(DEFEAT, defeat.outcome());
    }

    /** 同速・低速・差分・上下限それぞれで、成功率直前と境界の抽選結果を確認する。 */
    @Test void escapeUsesSpeedDifferenceClampedToOneThroughHundred() {
        for (int[] values : new int[][] {{75, 100, 1}, {75, 75, 1}, {100, 75, 25}, {175, 75, 100}, {200, 75, 100}}) {
            var player = fighter(1, 0, 10, values[0], BattleAbilities.NONE);
            var enemy = fighter(1, 0, 10, values[1], BattleAbilities.NONE);
            assertEquals(values[2], player.stats().escapeChanceAgainst(enemy.stats()));
            for (int roll : new int[] {values[2] - 1, Math.min(99, values[2])}) {
                var battle = new AutoBattle(player, enemy, BattleStrategy.ESCAPE, new Random() {
                    @Override public int nextInt(int bound) { if (bound == 21) return 10; assertEquals(100, bound); return roll; }
                });
                var events = battle.advanceTo(100.0 / values[0]);
                assertEquals(roll < values[2] ? ESCAPED : ONGOING, battle.outcome());
                assertTrue(events.stream().anyMatch(e -> e.type() == (roll < values[2] ? ESCAPE_SUCCEEDED : ESCAPE_FAILED)));
            }
        }
    }

    /** 不正な時刻・素早さを拒否する。 */
    @Test void rejectsInvalidTimeAndStats() {
        assertThrows(IllegalArgumentException.class, () -> new BattleStats(1, 0, 1, 0));
        var battle = fight(fighter(1, 0, 10, 100, BattleAbilities.NONE), fighter(1, 0, 10, 100, BattleAbilities.NONE));
        assertThrows(IllegalArgumentException.class, () -> battle.advanceTo(Double.NaN));
        battle.advanceTo(1);
        assertThrows(IllegalArgumentException.class, () -> battle.advanceTo(0));
    }
}
