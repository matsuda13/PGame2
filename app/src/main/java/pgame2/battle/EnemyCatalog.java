package pgame2.battle;

import java.util.List;
import java.util.random.RandomGenerator;

/** 主人公の成長によって変動しない敵マスタ。 */
public final class EnemyCatalog {
    /** 素材名や表示順と独立した敵の識別子。 */
    public enum Id { LIZARD, TURTLE, MUSHROOM, GOBLIN, BOAR, BEETLE, HEDGEHOG, CUSTOM }

    /** 表示情報・素材と遭遇危険度。 */
    public record Enemy(Id id, int danger, BattleFighter fighter, String description, String imageName) {
        /** シミュレーターの任意の敵。 */
        public Enemy(int danger, BattleFighter fighter, String description, String imageName) {
            this(Id.CUSTOM, danger, fighter, description, imageName);
        }
    }
    /** 初期の全敵は危険度1・通常HP100とする暫定設定。 */
    public static final List<Enemy> ALL = List.of(
            new Enemy(Id.LIZARD, 1, new BattleFighter("トカゲ戦士", 100, new BattleStats(20, 10, 10, 75), BattleAbilities.NONE),
                    "槍を持つ小さな戦士。", "enemy.png"),
            enemy(Id.TURTLE, "甲羅ガメ", "enemies/turtle.png", 15, 30, 8, 50, new BattleAbilities(2, 0, 0, 0, 0, 0), "防御力と堅牢を備えた重装型。"),
            enemy(Id.MUSHROOM, "コケキノコ", "enemies/mushroom.png", 12, 10, 8, 65, new BattleAbilities(0, 2, 0, 0, 0, 0), "傷を少しずつ回復する持久戦型。"),
            enemy(Id.GOBLIN, "小鬼の斥候", "enemies/goblin.png", 10, 5, 6, 120, new BattleAbilities(0, 0, 15, 0, 0, 0), "素早い攻撃と定期的な強撃。"),
            enemy(Id.BOAR, "暴れイノシシ", "enemies/boar.png", 14, 5, 8, 80, new BattleAbilities(0, 0, 0, 2, 0, 0), "長期戦ほど攻撃力が上昇する。"),
            enemy(Id.BEETLE, "突撃カブトムシ", "enemies/beetle.png", 20, 10, 8, 65, new BattleAbilities(0, 0, 0, 0, 2, 0), "最初の一撃が強烈。"),
            enemy(Id.HEDGEHOG, "トゲハリネズミ", "enemies/hedgehog.png", 17, 10, 8, 65, new BattleAbilities(0, 0, 0, 0, 0, 2), "攻撃を受けると反撃する。"));

    private EnemyCatalog() { }

    /** 個体差のない初期敵を作る。 */
    private static Enemy enemy(Id id, String name, String imageName, int attack, int defense, int toughness, int speed,
                               BattleAbilities abilities, String description) {
        return new Enemy(id, 1, new BattleFighter(name, 100, new BattleStats(attack, defense, toughness, speed), abilities),
                description, imageName);
    }

    /** 労働の危険度以下の敵から均等に一体選ぶ。 */
    public static Enemy draw(int danger, RandomGenerator random) {
        var candidates = ALL.stream().filter(enemy -> enemy.danger() <= danger).toList();
        if (candidates.isEmpty()) throw new IllegalArgumentException("この危険度では敵が出現しません");
        return candidates.get(random.nextInt(candidates.size()));
    }
}
