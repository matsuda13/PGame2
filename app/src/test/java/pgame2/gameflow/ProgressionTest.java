package pgame2.gameflow;

import java.util.Random;
import org.junit.jupiter.api.Test;
import pgame2.battle.SimpleBattle;
import pgame2.event.SituationEvents;
import pgame2.objective.SmallObjectives;
import static org.junit.jupiter.api.Assertions.*;
import static pgame2.gameflow.GameSession.Action.*;
import static pgame2.objective.SmallObjectives.Result.*;

class ProgressionTest {
    /** 候補選択と確率判定を境界値で再現する。 */
    private Random fixed(int value) {
        return new Random() {
            @Override public int nextInt(int bound) { return Math.min(value, bound - 1); }
        };
    }

    @Test
    void battleChanceBoundariesAndEscapeCompletion() {
        SimpleBattle battle = new SimpleBattle();
        assertTrue(battle.occurs(fixed(9), 0));
        assertFalse(battle.occurs(fixed(10), 0));
        assertTrue(battle.occurs(fixed(39), 30));
        assertFalse(battle.occurs(fixed(40), 30));
        assertFalse(battle.occurs(fixed(0), -100));
        assertTrue(battle.occurs(fixed(99), 200));
        GameSession game = new GameSession(fixed(0), new java.util.Random() { @Override public int nextInt(int bound) { return 0; } });
        game.work(game.getDailyWork().getFirst());
        assertEquals(75, game.getHp());
        assertEquals(130, game.getPlun());
        assertEquals(8, game.getHours());
        assertNotNull(game.getPendingEncounter());
        assertNull(game.getPendingBattle());
        game.chooseBattleStrategy(pgame2.battle.BattleStrategy.ESCAPE);
        var first = game.getPendingBattle();
        assertNotNull(first);
        assertEquals(200, first.playerHp());
        assertFalse(game.shouldEndDay());
        assertThrows(IllegalStateException.class, game::nextDay);
        assertThrows(IllegalStateException.class, () -> game.execute(REST));
        assertThrows(IllegalStateException.class, game::confirmBattleResult);
        first.advanceTo(100);
        assertEquals(75, game.getHp());
        assertFalse(game.shouldEndDay());
        assertThrows(IllegalStateException.class, game::nextDay);
        game.confirmBattleResult();
        assertNull(game.getPendingBattle());
        assertTrue(game.getBattleMessage().contains("逃走"));
        assertThrows(IllegalStateException.class, game::confirmBattleResult);
        game.work(game.getDailyWork().getFirst());
        game.chooseBattleStrategy(pgame2.battle.BattleStrategy.ESCAPE);
        assertNotSame(first, game.getPendingBattle());
        assertEquals(50, game.getHp());
        assertEquals(200, game.getPendingBattle().playerHp());
        game.getPendingBattle().advanceTo(100);
        game.confirmBattleResult();
        game.work(game.getDailyWork().getFirst());
        assertFalse(game.shouldEndDay());
        game.chooseBattleStrategy(pgame2.battle.BattleStrategy.ESCAPE);
        game.getPendingBattle().advanceTo(100);
        game.confirmBattleResult();
        assertTrue(game.shouldEndDay());
        game.nextDay();
        assertThrows(IllegalStateException.class, () -> game.work(game.getDailyWork().getFirst()));
        assertFalse(game.isGameOver());
        assertEquals(25, game.getHp());
        assertNull(game.getPendingBattle());
    }

    @Test
    void eventAnnouncementOverlapAndNoConsecutiveRepeat() {
        SituationEvents events = new SituationEvents(fixed(0));
        for (int day = 1; day <= 39; day++) {
            events.startDay(day);
            if (day == 1) {
                assertNull(events.getActive());
                assertEquals(SituationEvents.Kind.HEAT, events.getUpcoming());
            }
            if (day == 9 || day == 18) assertEquals(SituationEvents.Kind.HEAT, events.getActive());
            if (day == 16) {
                assertEquals(SituationEvents.Kind.HEAT, events.getActive());
                assertEquals(SituationEvents.Kind.BEASTS, events.getUpcoming());
            }
            if (day == 19 || day == 23) assertNull(events.getActive());
            if (day == 24) assertEquals(SituationEvents.Kind.BEASTS, events.getActive());
            if (day == 39) assertEquals(SituationEvents.Kind.HEAT, events.getActive());
        }
    }

    @Test
    void allEventModifiersAndRestAvailability() {
        for (int kind = 0; kind < 5; kind++) {
            GameSession game = new GameSession(fixed(kind), new java.util.Random() { @Override public int nextInt(int bound) { return 0; } });
            // イベント検証中に生活費不足による死亡が混ざらないよう、資金を用意する。
            game.changePlun(java.math.BigDecimal.valueOf(2000));
            game.execute(TRAIN);
            while (game.getDay() < 9) game.nextDay();
            if (kind == 0) {
                assertEquals(0, java.math.BigDecimal.valueOf(-32.5).compareTo(game.effects(WORK).hp()));
                assertEquals(0, java.math.BigDecimal.valueOf(-15).compareTo(game.effects(TRAIN).hp()));
            }
            if (kind == 2) assertEquals(0, java.math.BigDecimal.valueOf(45).compareTo(game.effects(WORK).plun()));
            if (kind == 3) {
                assertEquals(0, java.math.BigDecimal.valueOf(-30).compareTo(game.effects(TRAIN).hp()));
                assertEquals(0, java.math.BigDecimal.valueOf(6).compareTo(game.effects(TRAIN).workEfficiency()));
            }
            if (kind == 4) {
                assertEquals(100, game.getHp());
                assertEquals(11, game.getHours());
                assertEquals(0, java.math.BigDecimal.valueOf(5).compareTo(game.effects(REST).hours()));
                game.execute(TRAIN);
                game.nextDay();
                assertEquals(100, game.getHp());
                game.execute(REST);
                game.execute(TRAIN);
                assertFalse(game.unavailableReason(REST).isEmpty());
            }
            while (game.getDay() < 19) game.nextDay();
            assertEquals(12, game.getDailyHours());
            assertEquals(0, java.math.BigDecimal.valueOf(3).compareTo(game.effects(REST).hours()));
            assertEquals(0, java.math.BigDecimal.valueOf(-25).compareTo(game.effects(WORK).hp()));
            assertEquals(0, java.math.BigDecimal.valueOf(kind == 4 ? 57 : 39).compareTo(game.effects(WORK).plun()));
            assertEquals(0, java.math.BigDecimal.valueOf(3).compareTo(game.effects(TRAIN).workEfficiency()));
        }
    }

    @Test
    void allObjectiveConditionsDeadlinesAndNoRepeat() {
        for (int kind = 0; kind < 4; kind++) {
            SmallObjectives goals = new SmallObjectives(fixed(kind));
            goals.recordAction(true); goals.recordTraining(1);
            assertFalse(goals.startDay(4, 100));
            assertTrue(goals.startDay(5, 100));
            assertEquals(20, goals.getDeadline());
            SmallObjectives.Kind original = goals.getActive();
            assertFalse(goals.startDay(15, 100));
            assertEquals(NONE, goals.evaluate(5, 100, false));
            if (kind == 0) {
                assertEquals(NONE, goals.evaluate(6, 249, false));
                assertEquals(SUCCESS, goals.evaluate(6, 250, false));
            } else if (kind == 1) {
                assertEquals(NONE, goals.evaluate(20, 150, false));
                assertEquals(SUCCESS, goals.evaluate(20, 150, true));
            } else {
                int target = kind == 2 ? 8 : 15;
                for (int i = 0; i < target - 1; i++) { goals.recordAction(kind == 2); goals.recordTraining(kind == 3 ? 1 : 0); }
                assertEquals(NONE, goals.evaluate(6, 0, false));
                goals.recordAction(kind == 2); goals.recordTraining(kind == 3 ? 1 : 0);
                assertEquals(SUCCESS, goals.evaluate(6, 0, false));
            }
            assertEquals(NONE, goals.evaluate(20, 999, true));
            assertTrue(goals.startDay(25, 100));
            assertNotEquals(original, goals.getActive());
            assertEquals(FAILURE, goals.evaluate(40, 0, true));
        }
        SmallObjectives hold = new SmallObjectives(fixed(1));
        hold.startDay(5, 0);
        assertEquals(NONE, hold.evaluate(19, 200, true));
        assertEquals(FAILURE, hold.evaluate(20, 149, true));
    }

    @Test
    void trainingCountsGainsAndRewardIsGrantedOnlyOnce() {
        GameSession game = new GameSession(fixed(3), new java.util.Random() { @Override public int nextInt(int bound) { return 0; } });
        // Day 14までの生活費を確保し、報酬と生活費を含む収支を検証する。
        game.changePlun(java.math.BigDecimal.valueOf(1000));
        while (game.getDay() < 9) game.nextDay();
        for (int i = 0; i < 5; i++) {
            game.execute(TRAIN);
            game.execute(REST);
            game.nextDay();
        }
        assertEquals(30, game.getWorkEfficiency());
        assertEquals(510, game.getPlun()); // 初期100 + 準備1000 + 報酬60 - 13日分650。
        assertEquals(1, game.drainNotices().stream().filter(n -> n.contains("小目標達成")).count());
        assertTrue(game.drainNotices().isEmpty());
        game.nextDay();
        assertEquals(460, game.getPlun()); // 翌日は生活費50だけ減り、報酬は再付与されない。
    }
}
