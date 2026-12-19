package pgame2.gameflow;

import java.util.ArrayList;
import java.math.BigDecimal;
import pgame2.dungeon.DungeonRun;
import pgame2.dungeon.DungeonRun.Room;
import pgame2.common.Modifier;
import static pgame2.effect.EffectTarget.*;
import java.util.List;
import java.util.random.RandomGenerator;
import pgame2.battle.SimpleBattle;
import pgame2.battle.AutoBattle;
import pgame2.battle.BattleStats;
import pgame2.battle.BattleAbilities;
import pgame2.battle.BattleEncounter;
import pgame2.battle.BattleFighter;
import pgame2.battle.BattleStrategy;
import pgame2.battle.EnemyCatalog;
import pgame2.event.SituationEvents;
import pgame2.common.ModifierContext;
import pgame2.effect.EffectTarget;
import pgame2.effect.GameEffect;
import pgame2.item.Item;
import pgame2.item.ItemEffectManager;
import pgame2.objective.SmallObjectives;
import pgame2.train.Train;
import pgame2.train.TrainingAbility;
import pgame2.work.Work;

/** 数値はメニュー画像を参考にした調整前の試作用設定。 */
public class GameSession {
    /** 試作の体力上限。 */
    public static final int MAX_HP = 100;
    /** 一日に使用できる時間。 */
    public static final int DAILY_HOURS = 12;
    /** 生活費 */
    public static final int LIVING_COST = 50;

    /** 現在の日数。 */
    private int day = 1;
    /** 残り時間。 */
    private int hours = DAILY_HOURS;
    /** 持ち越す体力。 */
    private int hp = MAX_HP;
    /** アイテムで成長する、このゲームのHP上限。 */
    private int maxHp = MAX_HP;
    /** 所持プルン。 */
    private int plun;
    /** 蓄積した労働効率。 */
    private int workEfficiency;
    /** 購入情報と購入後の累積効果。 */
    private final ItemEffectManager items = new ItemEffectManager();
    /** 当日の行商人の商品。購入しても同じ来訪中は一覧に残す。 */
    private List<Item> travelerStock = List.of();
    /** 商品抽選済みの日。 */
    private int travelerStockDay = -1;
    /** 直近の日終了時の実際の生活費支払い額。 */
    private int lastLivingCostPaid;
    /** 直近の日終了時に生活費不足があったか。 */
    private boolean lastLivingCostShortage;

    /** 当日の候補。翌朝まで変更しない。 */
    private List<Work> dailyWork = List.of();

    /** 襲撃の抽選元。 */
    private final RandomGenerator random;
    /** 日替わり労働の抽選元。検証時には他の抽選から分離できる。 */
    private final RandomGenerator workRandom;
    /** 地下水路の配置用乱数。 */
    private final RandomGenerator layoutRandom;
    /** 初めて入口を開くまでは未抽選。 */
    private DungeonRun dungeon;
    /** 翌日以降も残る踏破印。 */
    private boolean conquered;
    /** 出発時の残り時間。 */
    private int departureHours;

    /** 簡易戦闘の処理。 */
    private final SimpleBattle battle = new SimpleBattle();
    /** 主人公の戦闘能力。鍛錬時に更新する。 */
    private BattleStats battleStats = BattleStats.INITIAL;
    /** 戦法選択から結果確認まで保持する遭遇情報。 */
    private BattleEncounter pendingEncounter;
    /** 直近の戦闘による通常HP損失。 */
    private int lastBattleHpLoss;
    /** 結果確認を待っている戦闘。 */
    private AutoBattle pendingBattle;
    /** 状況変化の管理。 */
    private final SituationEvents events;
    /** 小目標の管理。 */
    private final SmallObjectives objectives;
    /** 次の操作前に通知する内容。 */
    private final List<String> notices = new ArrayList<>();
    /** 行動結果に追記する襲撃結果。 */
    private String battleMessage = "";

    public GameSession() { this(RandomGenerator.getDefault()); }

    /** 抽選元を注入して再現可能な進行を作る。 */
    public GameSession(RandomGenerator random) { this(random, random); }

    /** 労働候補の抽選を独立して再現するための注入口。 */
    public GameSession(RandomGenerator random, RandomGenerator workRandom) {
        this(random, workRandom, RandomGenerator.getDefault());
    }

    /** 配置の抽選を本番と切り離す。 */
    public GameSession(RandomGenerator random, RandomGenerator workRandom, RandomGenerator layoutRandom) {
        this.layoutRandom = layoutRandom;
        this.random = random;
        this.workRandom = workRandom;
        plun = 100;
        events = new SituationEvents(random);
        objectives = new SmallObjectives(random);
        beginDay();
    }

    /** 補正済みのコマンド効果。 */
    public record Effects(BigDecimal hours, BigDecimal hp, BigDecimal plun, BigDecimal workEfficiency) { }

    /** 基本値に労働効率とイベントの補正を合算し、端数を保持する。 */
    public Effects effects(Action action) {
        BigDecimal hpChange = BigDecimal.valueOf(action.hp);
        BigDecimal income = BigDecimal.valueOf(action.plun);
        BigDecimal growth = BigDecimal.valueOf(action.workEfficiency);
        BigDecimal duration = BigDecimal.valueOf(action.hours);
        if (action == Action.WORK) return workEffects(dailyWork.getFirst());
        if (action == Action.TRAIN) {
            hpChange = calculate(TRAIN_HP_COST, -action.hp).negate();
            growth = calculate(TRAIN_WORK_EFFICIENCY_GAIN, action.workEfficiency);
        }
        if (action == Action.REST) {
            duration = calculate(REST_HOURS_COST, action.hours);
            hpChange = calculate(REST_HP_RECOVERY, action.hp);
        }
        return new Effects(duration, hpChange, income, growth);
    }

    /** 計算ごとに空のContextへ全補正を収集し、最後に基本値へ適用する。 */
    private BigDecimal calculate(EffectTarget target, int base, Modifier... intrinsic) {
        ModifierContext context = new ModifierContext();
        for (Modifier modifier : intrinsic) context.add(modifier);
        GameEffect.State state = effectState();
        events.collect(target, state, context);
        items.collect(target, state, context);
        return context.calculate(BigDecimal.valueOf(base));
    }

    /** 効果に渡す読み取り専用の状態を確定する。 */
    private GameEffect.State effectState() { return new GameEffect.State(hp, maxHp, plun, day); }

    /** コマンドを識別し、各機能の基本設定を共通の増減値として公開する。 */
    public enum Action {
        WORK("労働", "本日の候補から仕事を選ぶ", 0, 0, 0, 0),
        REST("休息", "ゆっくり休んで体力を回復", 3, 25, 0, 0),
        HEAL("回復魔法", "プルンを使って体力を大きく回復", 1, 40, -15, 0),
        TRAIN("鍛錬", "時間と育てる能力を選ぶ", Train.DEFAULT.getHours(),
                -Train.DEFAULT.getHpCost(), Train.DEFAULT.getPlunReward(), Train.DEFAULT.getWorkEfficiencyGain());
        /** 表示する行動名。 */
        public final String title;
        /** 行動の目的。 */
        public final String description;
        /** 消費時間。 */
        public final int hours;
        /** 体力の増減。 */
        public final int hp;
        /** プルンの増減。 */
        public final int plun;
        /** 労働効率の増減。 */
        public final int workEfficiency;

        Action(String title, String description, int hours, int hp, int plun, int workEfficiency) {
            this.title = title;
            this.description = description;
            this.hours = hours;
            this.hp = hp;
            this.plun = plun;
            this.workEfficiency = workEfficiency;
        }
    }

    /** 実行不可の理由。HPを消費し尽くす行動は死亡判定の対象として許可する。 */
    public String unavailableReason(Action action) {
        if (action == Action.WORK) return dailyWork.stream().anyMatch(work -> workUnavailableReason(work).isEmpty())
                ? "" : "実行可能な労働がありません";
        if (action == Action.TRAIN) return trainingUnavailableReason(TrainingAbility.WORK_EFFICIENCY, action.hours);
        if (isGameOver()) return "ゲームオーバーです";
        if (townBlocked()) return "戦闘または探索を終えてください";
        Effects effect = effects(action);
        if (BigDecimal.valueOf(hours).compareTo(effect.hours()) < 0
                && !(hours > 0 && items.allowsOvertime())) return "時間が足りません";
        if (BigDecimal.valueOf(plun).add(effect.plun()).signum() < 0) return "プルンが足りません";
        return "";
    }

    /** 実行条件を確認して資源へ反映する。 */
    public void execute(Action action) {
        if (action == Action.WORK) throw new IllegalStateException("労働を選択してください");
        if (action == Action.TRAIN) { train(TrainingAbility.WORK_EFFICIENCY, action.hours); return; }
        String reason = unavailableReason(action);
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        Effects effect = effects(action);
        BigDecimal timeCost = items.allowsOvertime() ? effect.hours().min(BigDecimal.valueOf(hours)) : effect.hours();
        changeHours(timeCost.negate());
        changeHp(effect.hp());
        changePlun(effect.plun());
        changeWorkEfficiency(effect.workEfficiency());
        battleMessage = "";
        if (isGameOver()) return;
        if (action == Action.REST) applyRecovery(items.restCompleted());
        objectives.recordAction(false);
        evaluateObjective(false);
    }

    /** 即時実行する行動の、日終了処理を含まない予測結果。 */
    public record ActionPreview(int hpAfter, int maxHpAfter, int hoursAfter, int plunAfter, int workEfficiencyAfter) { }

    /** 補正、資源ごとの端数処理、休息後の回復を状態変更なしで再現する。 */
    public ActionPreview previewAction(Action action) {
        if (action != Action.REST && action != Action.HEAL)
            throw new IllegalArgumentException("詳細画面から行動を選択してください");
        Effects effect = effects(action);
        BigDecimal cost = items.allowsOvertime() ? effect.hours().min(BigDecimal.valueOf(hours)) : effect.hours();
        int afterHp = Modifier.floor(BigDecimal.valueOf(hp).add(effect.hp()).max(BigDecimal.ZERO).min(BigDecimal.valueOf(maxHp)));
        int afterMax = maxHp;
        if (action == Action.REST && afterHp > 0) {
            GameEffect.Recovery recovery = items.restCompleted();
            afterMax = Math.addExact(maxHp, recovery.maxHp());
            afterHp = Modifier.floor(BigDecimal.valueOf((long) afterHp + recovery.maxHp() + recovery.hp())
                    .max(BigDecimal.ZERO).min(BigDecimal.valueOf(afterMax)));
        }
        return new ActionPreview(afterHp, afterMax, Modifier.floor(BigDecimal.valueOf(hours).subtract(cost)),
                Modifier.floor(BigDecimal.valueOf(plun).add(effect.plun())),
                Modifier.floor(BigDecimal.valueOf(workEfficiency).add(effect.workEfficiency())));
    }

    /** 当日の候補を読み取り専用で返す。 */
    public List<Work> getDailyWork() { return dailyWork; }

    /** 労働前の状態からコストと報酬を計算し、途中では丸めない。 */
    public Effects workEffects(Work work) {
        return new Effects(BigDecimal.valueOf(work.hours()), calculate(WORK_HP_COST, work.hpCost()).negate(),
                calculate(WORK_PLUN_REWARD, work.plunReward(), new Modifier(Modifier.Type.PERCENT,
                        BigDecimal.valueOf(workEfficiency).multiply(BigDecimal.valueOf(Work.EFFICIENCY_REWARD_PERCENT)))),
                BigDecimal.ZERO);
    }

    /** 表示・実行で共有する最終値。確率は危険度による禁止判定前の値。 */
    public record WorkPreview(int hours, int hpCost, int reward, int battleChance) { }
    /** 小目標や日終了処理を含まない、一回の労働結果。 */
    public record WorkResult(Work work, int day, int hours, int hpCost, int reward, boolean battleOccurred) { }

    /** 最終資源に反映した場合の実際の増減を返す。 */
    public WorkPreview previewWork(Work work) {
        Effects effect = workEffects(work);
        int hpAfter = Modifier.floor(BigDecimal.valueOf(hp).add(effect.hp()).min(BigDecimal.valueOf(maxHp)));
        int duration = items.allowsOvertime() ? Math.min(hours, work.hours()) : work.hours();
        return new WorkPreview(duration, hp - hpAfter,
                Modifier.floor(BigDecimal.valueOf(plun).add(effect.plun())) - plun,
                work.danger() == 0 ? 0 : Modifier.probability(calculate(BATTLE_CHANCE, work.battleChance())));
    }

    /** 候補・資源・戦闘待ちを開始直前にも検証する。 */
    public String workUnavailableReason(Work work) {
        if (isGameOver()) return "ゲームオーバーです";
        if (townBlocked()) return "戦闘または探索を終えてください";
        if (work == null) return "労働を選択してください";
        if (!dailyWork.contains(work)) return "本日の候補ではありません";
        if (hours < work.hours() && !(hours > 0 && items.allowsOvertime())) return "時間が足りません";
        if (hp - previewWork(work).hpCost() < 1) return "体力が足りません（HPを1以上残す必要があります）";
        return "";
    }

    /** 労働の資源反映、戦闘抽選、成長と小目標通知を一度だけ行う。 */
    public WorkResult work(Work work) {
        String reason = workUnavailableReason(work);
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        WorkPreview preview = previewWork(work);
        hours -= preview.hours();
        hp -= preview.hpCost();
        changePlun(BigDecimal.valueOf(preview.reward()));
        battleMessage = "";
        lastBattleHpLoss = 0;
        boolean encountered = work.danger() > 0 && battle.occurs(random, BigDecimal.valueOf(preview.battleChance()));
        if (encountered) {
            var enemy = EnemyCatalog.draw(work.danger(), random);
            pendingEncounter = new BattleEncounter(new BattleFighter("主人公", hp, battleStats, BattleAbilities.NONE), maxHp, enemy);
            battleMessage = "帰り道で" + enemy.fighter().name() + "に遭遇した！";
        }
        WorkResult result = new WorkResult(work, day, preview.hours(), preview.hpCost(), preview.reward(), encountered);
        items.workCompleted();
        objectives.recordAction(true);
        evaluateObjective(false);
        return result;
    }

    /** 表示と実行で共有する鍛錬の最終結果。 */
    public record TrainingPreview(TrainingAbility ability, int hours, int hpAfter, int before, int after) {
        public int gain() { return after - before; }
    }
    /** 育成対象の現在値を返す。 */
    public int abilityValue(TrainingAbility ability) {
        return switch (ability) {
            case WORK_EFFICIENCY -> workEfficiency;
            case ATTACK -> battleStats.attack();
            case DEFENSE -> battleStats.defense();
            case TOUGHNESS -> battleStats.toughness();
            case SPEED -> battleStats.speed();
        };
    }
    /** 使用状態を変えずに、補正と端数処理後の結果を予測する。 */
    public TrainingPreview previewTraining(TrainingAbility ability, int duration) {
        java.util.Objects.requireNonNull(ability);
        if (duration < 1 || duration > getDailyHours()) throw new IllegalArgumentException("鍛錬時間が範囲外です");
        int before = abilityValue(ability);
        int after = Modifier.floor(BigDecimal.valueOf(before).add(calculate(ability.effectTarget(), Math.multiplyExact(duration, ability.gainPerHour))));
        int hpAfter = Modifier.floor(BigDecimal.valueOf(hp).subtract(calculate(TRAIN_HP_COST, Math.multiplyExact(duration, Train.HP_COST_PER_HOUR))).max(BigDecimal.ZERO));
        return new TrainingPreview(ability, duration, hpAfter, before, after);
    }
    /** 砂時計の有無に関係なく、指定時間を確保する。 */
    public String trainingUnavailableReason(TrainingAbility ability, int duration) {
        if (ability == null) return "能力を選択してください";
        if (isGameOver()) return "ゲームオーバーです";
        if (townBlocked()) return "戦闘または探索を終えてください";
        if (duration < 1) return "1時間以上を指定してください";
        if (duration > hours || duration > getDailyHours()) return "時間が足りません";
        return "";
    }
    /** 能力と資源の反映後に使用日と小目標を更新する。 */
    public TrainingPreview train(TrainingAbility ability, int duration) {
        String reason = trainingUnavailableReason(ability, duration);
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        TrainingPreview result = previewTraining(ability, duration);
        BattleStats next = switch (ability) {
            case WORK_EFFICIENCY -> battleStats;
            case ATTACK -> new BattleStats(result.after(), battleStats.defense(), battleStats.toughness(), battleStats.speed());
            case DEFENSE -> new BattleStats(battleStats.attack(), result.after(), battleStats.toughness(), battleStats.speed());
            case TOUGHNESS -> new BattleStats(battleStats.attack(), battleStats.defense(), result.after(), battleStats.speed());
            case SPEED -> new BattleStats(battleStats.attack(), battleStats.defense(), battleStats.toughness(), result.after());
        };
        hours -= duration;
        hp = result.hpAfter();
        battleStats = next;
        if (ability == TrainingAbility.WORK_EFFICIENCY) workEfficiency = result.after();
        items.trainingCompleted(ability.effectTarget(), day);
        battleMessage = "";
        if (isGameOver()) return result;
        objectives.recordTraining(result.gain());
        evaluateObjective(false);
        return result;
    }

    /** 死亡判定を優先し、実行可能な行動がなくなったら日を終了する。 */
    public boolean shouldEndDay() {
        if (isGameOver() || townBlocked()) return false;
        if (trainingUnavailableReason(TrainingAbility.WORK_EFFICIENCY, 1).isEmpty()) return false;
        for (Action action : Action.values()) {
            if (unavailableReason(action).isEmpty()) return false;
        }
        return true;
    }

    /** 当日の期限判定後、翌日の状況と日次効果を適用する。 */
    public void nextDay() {
        if (isGameOver()) throw new IllegalStateException("ゲームオーバー後は翌日に進めません");
        if (townBlocked()) throw new IllegalStateException("戦闘または探索を終えてください");
        finishDay();
        if (isGameOver()) return;
        day++;
        beginDay();
    }

    /** 開催状態を切り替えてから朝の効果と予告を適用する。 */
    private void beginDay() {
        dungeon = null;
        String notice = events.startDay(day);
        if (!notice.isEmpty()) notices.add(notice.strip());
        List<Work> pool = new ArrayList<>(Work.CATALOG);
        List<Work> selected = new ArrayList<>();
        while (selected.size() < 2 && !pool.isEmpty()) selected.add(pool.remove(workRandom.nextInt(pool.size())));
        dailyWork = List.copyOf(selected);
        resetDailyHours();
        if (events.restoresHpAtDayStart()) restoreHpToMax();
        if (objectives.startDay(day, plun)) notices.add("小目標予告\n" + objectives.describe(plun));
    }

    /** 一日の終了直前の処理がある場合ここで行う */
    private void finishDay(){
        evaluateObjective(true);
        applyRecovery(items.dayEnd(effectState()));
        payLivingCost();
    }

    /** 条件判定後の成長と回復を一括反映する。最大HP増加分は現在HPにも加える。 */
    private void applyRecovery(GameEffect.Recovery recovery) {
        maxHp = Math.addExact(maxHp, recovery.maxHp());
        changeHp(BigDecimal.valueOf((long) recovery.maxHp() + recovery.hp()));
    }

    /** 生活費を支払う。払えない場合は残りの全plunを失い、hp-50（暫定） */
    private void payLivingCost(){
        int cost = getLivingCost();
        lastLivingCostShortage = plun < cost;
        lastLivingCostPaid = Math.max(0, Math.min(plun, cost));
        if(!lastLivingCostShortage){
            changePlun(BigDecimal.valueOf(-cost));
        } else {
            changePlun(BigDecimal.valueOf(-lastLivingCostPaid));
            changeHp(BigDecimal.valueOf(-50));
        }
    }

    /** 達成報酬を一度だけ付与し、操作前の通知へ送る。 */
    private void evaluateObjective(boolean endOfDay) {
        SmallObjectives.Result result = objectives.evaluate(day, plun, endOfDay);
        if (result == SmallObjectives.Result.NONE) return;
        if (result == SmallObjectives.Result.SUCCESS) changePlun(BigDecimal.valueOf(SmallObjectives.REWARD));
        notices.add(objectives.describe(plun));
    }

    /** 通知を取り出して重複表示を防ぐ。 */
    public List<String> drainNotices() {
        List<String> result = List.copyOf(notices);
        notices.clear();
        return result;
    }

    /** HPの最終値を切り捨て、既存の上下限を適用する。 */
    public void changeHp(BigDecimal delta) {
        hp = Modifier.floor(BigDecimal.valueOf(hp).add(delta).max(BigDecimal.ZERO).min(BigDecimal.valueOf(maxHp)));
    }

    /** 所持プルンの最終値を切り捨てる。 */
    public void changePlun(BigDecimal delta) {
        int before = plun;
        plun = Modifier.floor(BigDecimal.valueOf(plun).add(delta));
        if (plun < before) items.plunSpent((long) before - plun);
    }

    /** 労働効率の最終値を切り捨てる。 */
    public void changeWorkEfficiency(BigDecimal delta) { workEfficiency = Modifier.floor(BigDecimal.valueOf(workEfficiency).add(delta)); }

    /** 残り時間の最終値を切り捨てる。 */
    public void changeHours(BigDecimal delta) { hours = Modifier.floor(BigDecimal.valueOf(hours).add(delta)); }

    /** 朝の全回復を適用する。 */
    private void restoreHpToMax() { hp = maxHp; }

    /** 翌日の使用可能時間にリセットする。 */
    private void resetDailyHours() { hours = getDailyHours(); }

    public int getDailyHours() { return Modifier.floor(calculate(EffectTarget.DAILY_HOURS, DAILY_HOURS)); }
    public int getLivingCost() { return Modifier.floor(calculate(EffectTarget.LIVING_COST, LIVING_COST)); }
    public int getLastLivingCostPaid() { return lastLivingCostPaid; }
    public boolean hadLivingCostShortage() { return lastLivingCostShortage; }
    public int getMaxHp() { return maxHp; }
    public boolean owns(Item item) { return items.owns(item); }
    public boolean isTravelerDay() { return day == 1 || day % 10 == 0; }

    /** 常設商品、または来訪日ごとに一度だけ抽選した最大3商品の一覧を返す。 */
    public List<Item> shopItems(boolean traveler) {
        if (!traveler) return java.util.Arrays.stream(Item.values()).filter(item -> !item.traveler()).toList();
        if (!isTravelerDay()) return List.of();
        if (travelerStockDay != day) {
            List<Item> pool = new ArrayList<>(java.util.Arrays.stream(Item.values())
                    .filter(Item::traveler).filter(item -> !owns(item)).toList());
            List<Item> selected = new ArrayList<>();
            while (selected.size() < 3 && !pool.isEmpty()) selected.add(pool.remove(random.nextInt(pool.size())));
            travelerStock = List.copyOf(selected);
            travelerStockDay = day;
        }
        return travelerStock;
    }

    /** 支払い直前にも購入可否を確認する。 */
    public String purchaseUnavailableReason(Item item) {
        if (isGameOver()) return "ゲームオーバーです";
        if (townBlocked()) return "戦闘または探索を終えてください";
        if (owns(item)) return "購入済みです";
        if (!shopItems(item.traveler()).contains(item)) return "この商品は販売されていません";
        if (plun < item.price()) return "プルンが足りません";
        return "";
    }

    /** 代金を支払ってから所持品へ登録する。購入品自身には今回の支出を通知しない。 */
    public void purchase(Item item) {
        String reason = purchaseUnavailableReason(item);
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        changePlun(BigDecimal.valueOf(-item.price()));
        items.acquire(item);
    }
    public String getEventDescription() { return events.describe(); }
    public String getObjectiveDescription() { return objectives.describe(plun); }
    public BattleStats getBattleStats() { return battleStats; }
    public AutoBattle getPendingBattle() { return pendingBattle; }

    public BattleEncounter getPendingEncounter() { return pendingEncounter; }
    public boolean hasPendingEncounter() { return pendingEncounter != null; }
    public int getLastBattleHpLoss() { return lastBattleHpLoss; }

    /** 戦法を確定し、本番開始または累積消費に含めないプルン放棄を実行する。 */
    public void chooseBattleStrategy(BattleStrategy strategy) {
        if (pendingEncounter == null || pendingBattle != null)
            throw new IllegalStateException("戦法を選択できる遭遇がありません");
        if (!pendingEncounter.canChoose(strategy)) throw new IllegalArgumentException("選択できない戦法です");
        if (strategy == BattleStrategy.ABANDON_PLUN) {
            int before = plun;
            plun = BattleStrategy.plunAfterAvoidance(plun);
            battleMessage = pendingEncounter.enemy().fighter().name() + "との戦闘を回避した。"
                    + (before - plun) + " PLNを放棄。通常HP損失 0。";
            pendingEncounter = null;
        } else {
            pendingBattle = pendingEncounter.start(strategy, random);
        }
    }

    /** 終了結果を一度だけ通常HPへ反映して、ゲーム進行を解放する。 */
    public void confirmBattleResult() {
        if (pendingBattle == null || !pendingBattle.isFinished())
            throw new IllegalStateException("戦闘が終了していません");
        int after = pendingEncounter.player().normalHpAfter(pendingBattle.playerHp(), pendingEncounter.normalMaxHp());
        lastBattleHpLoss = pendingEncounter.player().normalHp() - after;
        hp = after;
        String result = switch (pendingBattle.outcome()) {
            case VICTORY -> "勝利した！";
            case DEFEAT -> "敗北した。";
            case ESCAPED -> "逃走に成功した。";
            case DRAW -> "引き分け。互いの実力を認め、軽くハグして帰宅した。";
            case ONGOING -> throw new IllegalStateException("戦闘が終了していません");
        };
        battleMessage = pendingEncounter.enemy().fighter().name() + "との戦闘：" + result
                + " 通常HP損失 " + lastBattleHpLoss + "。";
        var outcome = pendingBattle.outcome();
        pendingBattle = null;
        pendingEncounter = null;
        if (dungeon != null && dungeon.active()) {
            int before = dungeon.cargo();
            settleDungeon(dungeon.resolve(outcome, hp, hours));
            battleMessage += " 荷物 " + before + " → " + dungeon.cargo() + " PLN";
        }
    }

    /** 戦闘中と探索の階の間は町へ戻れない。 */
    private boolean townBlocked() {
        return hasPendingEncounter() || dungeon != null && dungeon.active();
    }

    public boolean dungeonUsed() { return dungeon != null && dungeon.used(); }
    public boolean conquered() { return conquered; }

    /** 入口の開き直しでは配置を変更しない。 */
    public DungeonRun dungeon() {
        if (dungeon == null) dungeon = DungeonRun.open(layoutRandom);
        return dungeon;
    }

    /** 砂時計の時間特例は適用しない。 */
    public String dungeonUnavailableReason() {
        if (isGameOver()) return "通常HPがありません";
        if (hasPendingEncounter()) return "戦闘中です";
        if (dungeon != null && dungeon.finished()) return "本日は挑戦済みです";
        if (hours < DungeonRun.HOURS) return "残り時間が2時間未満です";
        if (getBattleStats().toughness() <= 0) return "タフさが必要です";
        return "";
    }

    /** 予測と本番は同じ配置と現在能力を使う。 */
    public BattleEncounter previewDungeon(Room room) {
        return new BattleEncounter(new BattleFighter("主人公", hp, getBattleStats(), BattleAbilities.NONE),
                maxHp, dungeon().enemies().get(room));
    }

    /** 戦法・道の検証後に時間と挑戦権を使う。 */
    public void startDungeonBattle(Room room, BattleStrategy strategy) {
        String reason = dungeonUnavailableReason();
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        BattleEncounter encounter = previewDungeon(room);
        DungeonRun next = dungeon.start(room, hp);
        AutoBattle fight = encounter.start(strategy, random);
        if (!dungeon.used()) departureHours = hours;
        dungeon = next;
        hours -= DungeonRun.HOURS;
        pendingEncounter = encounter;
        pendingBattle = fight;
    }

    /** 自主帰還で荷物を確定する。 */
    public void returnFromDungeon() {
        settleDungeon(dungeon().leave());
    }

    /** 帰還時だけ所持金を増やし、生活費の支払い前に目標を判定する。 */
    private void settleDungeon(DungeonRun next) {
        dungeon = next;
        if (!next.finished()) return;
        conquered |= next.cleared();
        if (next.cargo() > 0) {
            changePlun(BigDecimal.valueOf(next.cargo()));
            evaluateObjective(false);
        }
    }

    /** 結果画面と行動ログで共有する精算内容。 */
    public String dungeonSummary() {
        if (dungeon == null || !dungeon.finished()) throw new IllegalStateException("探索が未精算です");
        return (dungeon.cleared() ? "地下水路踏破" : isGameOver() ? "探索中に力尽きた" : "地下水路から帰還")
                + "　持ち帰り " + dungeon.cargo() + " PLN　通常HP " + dungeon.startHp() + " → " + hp
                + "　使用 " + (departureHours - hours) + "時間";
    }

    public String getBattleMessage() { return battleMessage; }

    public int getDay() { return day; }
    public int getHours() { return hours; }
    public int getHp() { return hp; }
    public int getPlun() { return plun; }
    public int getWorkEfficiency() { return workEfficiency; }
    public boolean isGameOver() { return hp <= 0; }
}
