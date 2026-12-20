package pgame2.battle;

import java.util.Objects;
import java.util.random.RandomGenerator;

/** 戦法選択・予測・本番で共有する、変更不能な遭遇情報。 */
public record BattleEncounter(BattleFighter player, int normalMaxHp, EnemyCatalog.Enemy enemy) {
    public BattleEncounter {
        Objects.requireNonNull(player);
        Objects.requireNonNull(enemy);
        if (normalMaxHp < player.normalHp()) throw new IllegalArgumentException("通常HPが上限を超えています");
    }

    /** タフさ0では放棄による回避だけを許可する。 */
    public boolean canChoose(BattleStrategy strategy) {
        return strategy != null && (strategy == BattleStrategy.ABANDON_PLUN || player.stats().toughness() > 0);
    }

    /** 予測と本番にそれぞれ独立した戦闘状態を作る。 */
    public AutoBattle start(BattleStrategy strategy, RandomGenerator random) {
        if (!canChoose(strategy) || strategy == BattleStrategy.ABANDON_PLUN)
            throw new IllegalArgumentException("この戦法では戦闘を開始できません");
        return new AutoBattle(player, enemy.fighter(), strategy, random);
    }
}
