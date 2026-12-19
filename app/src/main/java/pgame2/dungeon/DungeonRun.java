package pgame2.dungeon;

import java.util.EnumMap;
import java.util.Map;
import java.util.random.RandomGenerator;
import pgame2.battle.AutoBattle.Outcome;
import pgame2.battle.BattleFighter;
import pgame2.battle.EnemyCatalog;
import pgame2.battle.EnemyCatalog.Enemy;
import pgame2.battle.EnemyCatalog.Id;

/** 当日の配置と探索の進行。戦闘確定時と結果確認時にだけ次の状態を作る。 */
public record DungeonRun(Map<Room, Enemy> enemies, int floor, int cargo, int startHp,
                         Room fighting, boolean finished) {
    /** 一戦の所要時間。 */
    public static final int HOURS = 2;

    /** 地下水路の道順・荷物と敵候補。 */
    public enum Room {
        CELLAR(1, "水車の床下", 20, Id.MUSHROOM, Id.HEDGEHOG),
        BRIDGE(2, "石橋", 35, Id.TURTLE, Id.BOAR),
        DOCK(2, "荷揚げ場", 55, Id.GOBLIN, Id.BEETLE),
        GATE(3, "水門", 90, Id.LIZARD);

        /** 階・場所・荷物の価値。 */
        public final int floor, reward;
        public final String title;
        /** この場所に配置できる敵。 */
        private final Id[] candidates;

        Room(int floor, String title, int reward, Id... candidates) {
            this.floor = floor;
            this.title = title;
            this.reward = reward;
            this.candidates = candidates;
        }

        /** マスタの能力を維持し、探索専用の最大戦闘HPだけを指定する。 */
        private Enemy draw(RandomGenerator random) {
            Id id = candidates.length == 1 ? candidates[0] : candidates[random.nextInt(candidates.length)];
            Enemy source = EnemyCatalog.ALL.stream().filter(e -> e.id() == id).findFirst().orElseThrow();
            int hp = switch (id) {
                case MUSHROOM, HEDGEHOG -> 45;
                case TURTLE -> 162;
                case GOBLIN -> 168;
                case BEETLE -> 207;
                default -> 0;
            };
            if (hp == 0) return source;
            var f = source.fighter();
            return new Enemy(id, source.danger(), new BattleFighter(f.name(), f.normalHp(), f.stats(),
                    f.abilities(), hp), source.description(), source.imageName());
        }
    }

    /** 入口を初めて開いた日に全候補を確定する。 */
    public static DungeonRun open(RandomGenerator random) {
        var map = new EnumMap<Room, Enemy>(Room.class);
        for (Room room : Room.values()) map.put(room, room.draw(random));
        return new DungeonRun(Map.copyOf(map), 1, 0, 0, null, false);
    }

    public boolean used() { return startHp > 0; }
    public boolean active() { return used() && !finished; }
    public boolean cleared() { return floor > Room.GATE.floor; }

    /** 戦闘開始時にだけ道と出発HPを確定する。 */
    public DungeonRun start(Room room, int hp) {
        if (finished || fighting != null || room.floor != floor || hp <= 0)
            throw new IllegalStateException("この場所には進めません");
        return new DungeonRun(enemies, floor, cargo, used() ? startHp : hp, room, false);
    }

    /** 勝敗に応じて荷物と次階を決める。死亡時は救出されない。 */
    public DungeonRun resolve(Outcome outcome, int hp, int hours) {
        if (fighting == null || outcome == Outcome.ONGOING) throw new IllegalStateException("戦闘結果がありません");
        boolean win = outcome == Outcome.VICTORY;
        int goods = switch (outcome) {
            case VICTORY -> cargo + fighting.reward;
            case DEFEAT -> hp == 0 ? 0 : cargo / 2;
            default -> cargo;
        };
        return new DungeonRun(enemies, win ? floor + 1 : floor, goods, startHp, null,
                !win || fighting == Room.GATE || hours < HOURS);
    }

    /** 次の戦闘を始めずに帰る。 */
    public DungeonRun leave() {
        if (!active() || fighting != null) throw new IllegalStateException("帰還できません");
        return new DungeonRun(enemies, floor, cargo, startHp, null, true);
    }
}
