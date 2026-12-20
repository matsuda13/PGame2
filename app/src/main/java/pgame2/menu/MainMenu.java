package pgame2.menu;

import java.math.BigDecimal;
import pgame2.common.Modifier;
import pgame2.battle.BattleDialog;
import pgame2.battle.BattlePreparationPanel;
import pgame2.animation.AnimationEffectManager;

import java.awt.*;
import java.util.EnumMap;
import javax.swing.*;
import pgame2.dungeon.DungeonDialog;
import javax.swing.border.EmptyBorder;
import pgame2.gameflow.GameSession;
import pgame2.gameflow.GameSession.Action;
import pgame2.shop.ShopCatalog.Merchant;
import pgame2.shop.ShopPanel;
import pgame2.train.TrainingPanel;
import pgame2.train.TrainingAbility;
import pgame2.work.WorkPanel;

/** ステータス・行動選択・行動ログをまとめたメニュー。 */
public class MainMenu extends JPanel {
    /** カードの紙色。 */
    private static final Color PAPER = new Color(248, 242, 225);
    /** 本文の色。 */
    private static final Color INK = new Color(41, 53, 65);
    /** 操作ボタンの色。 */
    private static final Color BLUE = new Color(69, 126, 163);
    /** カーソルが乗っている即時実行コマンド。 */
    private Action hoveredAction;
    /** 現在のゲーム状態。 */
    private GameSession session;
    /** 画面上の演出を統括する。 */
    private final AnimationEffectManager animations = new AnimationEffectManager(this);
    /** 直前に表示した所持金。 */
    private int shownPlun;
    /** 直前に表示した労働効率。 */
    private int shownWorkEfficiency;
    /** 初期表示で演出を省略するための状態。 */
    private boolean statusInitialized;
    /** 日付表示。 */
    private final JLabel day = label("", 27);
    /** 所持プルン表示。 */
    private final PreviewValueLabel plun = new PreviewValueLabel("プルン");
    /** 労働効率表示。 */
    private final PreviewValueLabel workEfficiency = new PreviewValueLabel("労働効率");
    /** 鍛錬画面と同じ順序で表示する戦闘能力値。 */
    private final EnumMap<TrainingAbility, JLabel> battleAbilityLabels = new EnumMap<>(TrainingAbility.class);
    /** 体力表示。 */
    private final PreviewGauge hp = meter(GameSession.MAX_HP, new Color(224, 113, 126));
    /** 残り時間表示。 */
    private final PreviewGauge hours = meter(GameSession.DAILY_HOURS, new Color(89, 177, 209));
    /** 行動結果と進行状況の表示。 */
    private final JLabel message = label("今日はどうしようかな…", 18);
    /** 時系列の行動ログ。 */
    private final JTextArea log = new JTextArea();
    /** 実行条件に合わせて更新するボタン。 */
    private final EnumMap<Action, JButton> buttons = new EnumMap<>(Action.class);
    /** 補正済み行動の説明欄。 */
    private final EnumMap<Action, JLabel> effectLabels = new EnumMap<>(Action.class);
    /** 小目標とイベントの状態欄。 */
    private final JLabel progress = label("", 14);
    /** 任意の日終了ボタン。 */
    private final JButton endDay = button("一日を終了する");
    /** ゲームオーバー時の再開始ボタン。 */
    private final JButton restart = button("最初からやり直す");
    /** 出現日にだけ表示する行商人カード。 */
    private JPanel travelerCard;
    /** 行商人カードと一緒に表示を切り替える余白。 */
    private final Component travelerGap = Box.createHorizontalStrut(10);
    /** 一日開始時の体力。 */
    private int startHp;
    /** 一日開始時の所持金。 */
    private int startPlun;
    /** 一日開始時の労働効率。 */
    private int startWorkEfficiency;

    /** サンプルの三列構成をリサイズ可能なレイアウトで組み立てる。 */
    public MainMenu() { this(new GameSession()); }

    /** 指定セッションの状態から画面を作る。 */
    public MainMenu(GameSession session) {
        this.session = session;
        startHp = session.getHp();
        startPlun = session.getPlun();
        startWorkEfficiency = session.getWorkEfficiency();
        setLayout(new BorderLayout(18, 18));
        setBackground(new Color(73, 63, 54));
        setBorder(new EmptyBorder(22, 22, 22, 22));
        add(createStatus(), BorderLayout.WEST);
        JPanel center = new JPanel(new BorderLayout(0, 16));
        center.setOpaque(false);
        JPanel scene = new JPanel(new BorderLayout());
        scene.setBackground(new Color(224, 231, 212));
        message.setBorder(new EmptyBorder(16, 18, 12, 18));
        scene.add(message, BorderLayout.NORTH);
        scene.add(new PlunPicture(), BorderLayout.CENTER);
        progress.setBorder(new EmptyBorder(8, 18, 8, 18));
        scene.add(progress, BorderLayout.SOUTH);
        center.add(scene, BorderLayout.CENTER);
        center.add(createActionMenu(), BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);
        add(createLog(), BorderLayout.EAST);
        showNotices();
        refresh();
    }

    /** 日付・資源・鍛錬対象の能力を左側へ配置する。 */
    private JPanel createStatus() {
        JPanel panel = paper();
        panel.setPreferredSize(new Dimension(205, 0));
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        for (JComponent item : new JComponent[] {day, label("晴れ（試作表示）", 15),
                label("HP", 18), hp, label("残り時間", 18), hours, plun, workEfficiency}) {
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            panel.add(item);
            panel.add(Box.createVerticalStrut(12));
        }
        JPanel abilities = new JPanel(new GridLayout(0, 1, 0, 8));
        abilities.setOpaque(false);
        abilities.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (TrainingAbility ability : TrainingAbility.values()) {
            if (ability == TrainingAbility.WORK_EFFICIENCY) continue;
            JLabel value = label(ability.title, 18);
            battleAbilityLabels.put(ability, value);
            abilities.add(value);
        }
        abilities.setMaximumSize(new Dimension(Integer.MAX_VALUE, abilities.getPreferredSize().height));
        panel.add(abilities);
        panel.add(Box.createVerticalStrut(12));
        panel.add(Box.createVerticalGlue());
        panel.add(label("ぷるぷるサバイバル", 15));
        return panel;
    }

    /** カードの寸法を保ち、行動メニューだけを横方向へスクロールする。 */
    private JScrollPane createActionMenu() {
        JPanel actions = new JPanel();
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        actions.setOpaque(false);
        for (Action action : Action.values()) {
            actions.add(createAction(action));
            if (action == Action.WORK) {
                actions.add(Box.createHorizontalStrut(10));
                actions.add(createDungeon());
            }
            actions.add(Box.createHorizontalStrut(10));
        }
        actions.add(createShop(Merchant.PERMANENT));
        actions.add(travelerGap);
        travelerCard = createShop(Merchant.TRAVELER);
        actions.add(travelerCard);
        JScrollPane scroll = new JScrollPane(actions,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getHorizontalScrollBar().setUnitIncrement(24);
        return scroll;
    }

    /** 入口の閲覧は挑戦済みでも可能。 */
    private final JButton explore = button("入口を見る");
    /** 本日の挑戦権と踏破印。 */
    private final JLabel dungeonInfo = label("", 15);

    /** 地下水路から帰還したときだけ行動完了として記録する。 */
    private JPanel createDungeon() {
        JPanel card = actionCard("探索");
        card.add(dungeonInfo, BorderLayout.CENTER);
        explore.addActionListener(event -> {
            hoveredAction = null;
            clearActionPreview();
            boolean used = session.dungeonUsed();
            new DungeonDialog(SwingUtilities.getWindowAncestor(this), session).setVisible(true);
            if (!used && session.dungeonUsed()) {
                append(session.dungeonSummary());
                actionCompleted("探索");
            }
        });
        card.add(explore, BorderLayout.SOUTH);
        return card;
    }

    /** 共通のカード寸法と内部レイアウトを設定する。 */
    private JPanel actionCard(String name) {
        JPanel panel = paper();
        panel.setLayout(new BorderLayout(0, 12));
        JLabel title = label(name, 22);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        panel.add(title, BorderLayout.NORTH);
        Dimension size = new Dimension(165, 265);
        panel.setPreferredSize(size);
        panel.setMinimumSize(size);
        panel.setMaximumSize(size);
        return panel;
    }

    /** 時間や資源を消費せず、指定された商人の画面を開く。 */
    private JPanel createShop(Merchant merchant) {
        JPanel panel = actionCard(merchant == Merchant.PERMANENT ? "ショップ" : "行商人");
        panel.add(label("<html><body style='width:100px'>アイテムを購入する</body></html>", 15),
                BorderLayout.CENTER);
        JButton openShop = button("実行する");
        openShop.addActionListener(event -> {
            hoveredAction = null;
            clearActionPreview();
            int before = session.getPlun();
            ShopPanel.open(this, merchant, session);
            if (before != session.getPlun()) {
                append(merchant.title + "で買い物：プルン " + signed(session.getPlun() - before));
                message.setText("買い物が終わりました。アイテムの効果が有効になりました。");
            }
            refresh();
        });
        panel.add(openShop, BorderLayout.SOUTH);
        return panel;
    }

    /** 行動の効果と実行ボタンを同じカードへ配置する。 */
    private JPanel createAction(Action action) {
        JPanel panel = actionCard(action.title);
        JLabel effects = label("", 15);
        effectLabels.put(action, effects);
        panel.add(effects, BorderLayout.CENTER);
        JButton execute = button("実行する");
        execute.addActionListener(event -> {
            hoveredAction = null;
            clearActionPreview();
            if (action == Action.TRAIN) openTraining();
            else if (action == Action.WORK) openWork();
            else execute(action);
        });
        buttons.put(action, execute);
        panel.add(execute, BorderLayout.SOUTH);
        if (action == Action.REST || action == Action.HEAL) installActionHover(panel, panel, action);
        return panel;
    }

    /** 子部品間の移動では消さず、カードを離れた時だけ予測を解除する。 */
    private void installActionHover(Component component, JPanel card, Action action) {
        component.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) {
                hoveredAction = action;
                showActionPreview(action);
            }
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                Point point = SwingUtilities.convertPoint(component, event.getPoint(), card);
                if (!card.contains(point) && hoveredAction == action) {
                    hoveredAction = null;
                    clearActionPreview();
                }
            }
        });
        if (component instanceof Container parent)
            for (Component child : parent.getComponents()) installActionHover(child, card, action);
    }

    /** 即時行動の補正済み予測を、ゲーム状態を変えずに表示する。 */
    private void showActionPreview(Action action) {
        if (session.isGameOver() || session.hasPendingEncounter()) { clearActionPreview(); return; }
        var preview = session.previewAction(action);
        String reason = session.unavailableReason(action);
        hp.showPreview(session.getHp(), preview.hpAfter(), preview.maxHpAfter(), reason);
        hours.showPreview(session.getHours(), preview.hoursAfter(), reason);
        plun.showPreview(session.getPlun(), preview.plunAfter(), reason);
        workEfficiency.showPreview(session.getWorkEfficiency(), preview.workEfficiencyAfter(), reason);
        repaint();
    }

    /** スクロール可能なログと進行操作を右側へ配置する。 */
    private JPanel createLog() {
        JPanel panel = paper();
        panel.setPreferredSize(new Dimension(270, 0));
        panel.setLayout(new BorderLayout(0, 16));
        panel.add(label("行動ログ", 23), BorderLayout.NORTH);
        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);
        log.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
        log.setBackground(INK);
        log.setForeground(PAPER);
        log.setMargin(new Insets(12, 12, 12, 12));
        log.setText("Day 1 — 一日の始まり\n");
        panel.add(new JScrollPane(log), BorderLayout.CENTER);
        JPanel controls = new JPanel(new GridLayout(0, 1, 0, 10));
        controls.setOpaque(false);
        endDay.addActionListener(event -> finishDay());
        controls.add(endDay);
        restart.addActionListener(event -> restart());
        controls.add(restart);
        panel.add(controls, BorderLayout.SOUTH);
        return panel;
    }

    /** 実際の増減を記録し、死亡・日終了を順に判定する。 */
    private void execute(Action action) {
        int oldHp = session.getHp();
        int time = 8 + session.getDailyHours() - session.getHours();
        GameSession.Effects effect = session.effects(action);
        int plunChange = Modifier.floor(BigDecimal.valueOf(session.getPlun()).add(effect.plun())) - session.getPlun();
        int workEfficiencyChange = Modifier.floor(BigDecimal.valueOf(session.getWorkEfficiency()).add(effect.workEfficiency())) - session.getWorkEfficiency();
        session.execute(action);
        append(String.format("%02d:00  %s\nHP %s / プルン %s / 労働効率 %s\n",
                time, action.title, signed(session.getHp() - oldHp), signed(plunChange), signed(workEfficiencyChange)));
        if (!session.getBattleMessage().isEmpty()) append(session.getBattleMessage());
        if (session.hasPendingEncounter()) {
            refresh();
            resolveEncounter();
            append(session.getBattleMessage());
        }
        actionCompleted(action.title);
    }

    /** 戦法確定後にだけ戦闘を開始し、回避時は観戦画面を開かない。 */
    private void resolveEncounter() {
        var encounter = session.getPendingEncounter();
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog preparation = new JDialog(owner, "戦法を選択", Dialog.ModalityType.APPLICATION_MODAL);
        preparation.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        preparation.setContentPane(new BattlePreparationPanel(encounter, session.getPlun(), strategy -> {
            session.chooseBattleStrategy(strategy);
            preparation.dispose();
        }));
        preparation.pack();
        preparation.setMinimumSize(preparation.getSize());
        preparation.setLocationRelativeTo(owner);
        preparation.setVisible(true);
        if (session.getPendingBattle() != null) {
            new BattleDialog(owner, session.getPendingBattle(), encounter.enemy()).setVisible(true);
            session.confirmBattleResult();
        }
    }

    /** 行動後の通知・演出・死亡判定・日終了をまとめる。 */
    private void actionCompleted(String title) {
        message.setText(title + "が終わった！");
        showNotices();
        refresh();
        if (session.isGameOver()) {
            message.setText("HPが0になりました。ゲームオーバー。");
            append("GAME OVER — 最初からやり直せます。\n");
        } else if (session.shouldEndDay()) {
            finishDay();
        }
    }

    /** 結果を残して繰り返し操作できる労働画面を開く。 */
    protected void openWork() {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "労働", Dialog.ModalityType.APPLICATION_MODAL);
        WorkPanel panel = createWorkPanel(dialog::dispose);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) { panel.requestClose(); }
        });
        dialog.setContentPane(panel);
        dialog.pack();
        dialog.setMinimumSize(dialog.getSize());
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /** 労働結果を記録し、戦闘確認後に既存の日終了・死亡判定へ接続する。 */
    protected WorkPanel createWorkPanel(Runnable close) {
        WorkPanel panel = new WorkPanel(() -> new WorkPanel.State(session.getDay(), session.getHours(), session.getHp(),
                session.getMaxHp(), session.getPlun(), session.getDailyWork()), work -> {
                    var value = session.previewWork(work);
                    return new WorkPanel.Preview(value.hours(), value.hpCost(), value.reward(), value.battleChance());
                }, session::workUnavailableReason, work -> {
                    int time = 8 + session.getDailyHours() - session.getHours();
                    var result = session.work(work);
                    append(String.format("%02d:00  労働（%s）\nHP -%d / プルン +%d / 時間 -%d\n",
                            time, work.name(), result.hpCost(), result.reward(), result.hours()));
                    if (session.hasPendingEncounter()) {
                        append(session.getBattleMessage());
                        refresh();
                        resolveEncounter();
                        append(session.getBattleMessage());
                    }
                    String battleResult = result.battleOccurred() ? session.getBattleMessage() : "戦闘なし";
                    actionCompleted(work.name());
                    if (session.isGameOver()) close.run();
                    return "<html>Day " + result.day() + "  " + work.name() + " 完了<br>獲得 " + result.reward()
                            + " PLN / 消費 " + result.hours() + "時間 / HP損失 " + result.hpCost()
                            + "<br>" + battleResult + "</html>";
                }, close);
        panel.setSelectionListener(work -> {
            if (work == null || session.isGameOver()) { clearActionPreview(); return; }
            var preview = session.previewWork(work);
            String reason = session.workUnavailableReason(work);
            hp.showPreview(session.getHp(), session.getHp() - preview.hpCost(), reason);
            hours.showPreview(session.getHours(), session.getHours() - preview.hours(), reason);
            plun.showPreview(session.getPlun(), Math.addExact(session.getPlun(), preview.reward()), reason);
            workEfficiency.showPreview(session.getWorkEfficiency(), session.getWorkEfficiency(), reason);
            repaint();
        });
        return panel;
    }

    /** 行動の予測表示だけを解除する。 */
    private void clearActionPreview() {
        hp.clearPreview();
        hours.clearPreview();
        plun.clearPreview();
        workEfficiency.clearPreview();
        repaint();
    }

    /** 選択画面を閉じてから既存の行動後処理へ接続する。 */
    protected void openTraining() {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "鍛錬", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setContentPane(createTrainingPanel(dialog::dispose));
        dialog.pack();
        dialog.setMinimumSize(dialog.getSize());
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /** ダイアログとテストで共用する入力画面を作る。 */
    protected TrainingPanel createTrainingPanel(Runnable close) {
        TrainingPanel panel = new TrainingPanel(session.getHours(), session::abilityValue,
                (ability, duration) -> session.previewTraining(ability, duration).gain(),
                duration -> session.getHp() - session.previewTraining(TrainingAbility.WORK_EFFICIENCY, duration).hpAfter(),
                session::trainingUnavailableReason, (ability, duration) -> {
                    int oldHp = session.getHp();
                    int time = 8 + session.getDailyHours() - session.getHours();
                    GameSession.TrainingPreview result = session.train(ability, duration);
                    append(String.format("%02d:00  鍛錬（%s・%d時間）\nHP %s / %s +%d（%d → %d）\n",
                            time, ability.title, duration, signed(session.getHp() - oldHp), ability.title,
                            result.gain(), result.before(), result.after()));
                    close.run();
                    actionCompleted("鍛錬");
                }, () -> { clearActionPreview(); close.run(); });
        panel.setSelectionListener((ability, duration) -> {
            if (ability == null || session.isGameOver()) { clearActionPreview(); return; }
            var preview = session.previewTraining(ability, duration);
            String reason = session.trainingUnavailableReason(ability, duration);
            hp.showPreview(session.getHp(), preview.hpAfter(), reason);
            hours.showPreview(session.getHours(), session.getHours() - duration, reason);
            plun.showPreview(session.getPlun(), session.getPlun(), reason);
            workEfficiency.showPreview(session.getWorkEfficiency(),
                    ability == TrainingAbility.WORK_EFFICIENCY ? preview.after() : session.getWorkEfficiency(), reason);
            repaint();
        });
        return panel;
    }

    /** 一日の収支を表示してから資源を引き継ぎ、翌日を始める。 */
    private void finishDay() {
        hoveredAction = null;
        clearActionPreview();
        String summary = "Day " + session.getDay() + " が終わりました\n\n"
                + "HP " + startHp + " → " + session.getHp() + "\n"
                + "プルン " + startPlun + " → " + session.getPlun() + "\n"
                + "労働効率 " + startWorkEfficiency + " → " + session.getWorkEfficiency();
        JOptionPane.showOptionDialog(this, summary, "一日の終了", JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE, null, new String[] {"翌日へ"}, "翌日へ");
        append(summary + "\n");
        int finishedDay = session.getDay();
        int beforeHp = session.getHp();
        int beforeMaxHp = session.getMaxHp();
        session.nextDay();
        String summaryPayLivingCost = "Day " + finishedDay
                + (session.isGameOver() ? " の日終了処理\n\n" : " の日終了・翌朝の処理\n\n")
                + "生活費の支払い：" + session.getLastLivingCostPaid() + "プルン\n"
                + (session.hadLivingCostShortage() ? "生活費不足によりHPを50失いました。\n" : "")
                + "HP " + beforeHp + " → " + session.getHp() + "\n"
                + "最大HP " + beforeMaxHp + " → " + session.getMaxHp();
        JOptionPane.showOptionDialog(this, summaryPayLivingCost, "一日の終了", JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE, null, new String[] {"OK"}, "OK");
        append(summaryPayLivingCost + "\n");
        showNotices();
        if (session.isGameOver()) {
            message.setText("HPが0になりました。ゲームオーバー。");
            append("GAME OVER — 最初からやり直せます。\n");
            refresh();
            return;
        }
        startHp = session.getHp();
        startPlun = session.getPlun();
        startWorkEfficiency = session.getWorkEfficiency();
        append("Day " + session.getDay() + " — 一日の始まり\n");
        message.setText("新しい一日が始まりました。");
        refresh();
    }

    /** ゲームオーバー後に初期状態へ戻す。 */
    private void restart() {
        hoveredAction = null;
        clearActionPreview();
        animations.cancel();
        statusInitialized = false;
        session = new GameSession();
        startHp = session.getHp();
        startPlun = session.getPlun();
        startWorkEfficiency = session.getWorkEfficiency();
        log.setText("Day 1 — 一日の始まり\n");
        message.setText("今日はどうしようかな…");
        showNotices();
        refresh();
    }

    /** 最新の状態と実行条件を表示へ反映する。 */
    private void refresh() {
        explore.setEnabled(!session.isGameOver() && !session.hasPendingEncounter());
        dungeonInfo.setText("<html>地下水路" + (session.conquered() ? " 【踏破】" : "")
                + "<br>残り " + (session.dungeonUsed() ? 0 : 1) + " / 1 回<br><br>1戦 2時間<br>全3階・途中帰還可</html>");
        boolean travelerAvailable = session.isTravelerDay();
        travelerCard.setVisible(travelerAvailable);
        travelerGap.setVisible(travelerAvailable);
        day.setText("Day " + session.getDay());
        animations.gauges().show(hp, session.getHp(), session.getMaxHp(), 20);
        animations.gauges().show(hours, session.getHours(), session.getDailyHours(), 12);
        if (statusInitialized) {
            animations.texts().show(plun, session.getPlun() - shownPlun);
            animations.texts().show(workEfficiency, session.getWorkEfficiency() - shownWorkEfficiency);
        }
        shownPlun = session.getPlun();
        shownWorkEfficiency = session.getWorkEfficiency();
        statusInitialized = true;
        plun.showValue(session.getPlun());
        workEfficiency.showValue(session.getWorkEfficiency());
        battleAbilityLabels.forEach((ability, value) -> value.setText(ability.title + "   " + session.abilityValue(ability)));
        progress.setText("<html>" + (session.getObjectiveDescription() + "\n\n" + session.getEventDescription()).replace("\n", "<br>") + "</html>");
        buttons.forEach((action, button) -> {
            if (action == Action.WORK) {
                effectLabels.get(action).setText("<html><body style='width:100px'>本日の2種類から選択<br><br>時間・体力・報酬を比較して働く</body></html>");
                button.setEnabled(!session.isGameOver() && !session.hasPendingEncounter());
                return;
            }
            if (action == Action.TRAIN) {
                effectLabels.get(action).setText("<html><body style='width:100px'>5つの能力から選択<br><br>1時間から鍛錬可能<br>基本成長 +1 / 時間<br>基本HP消費 5 / 時間</body></html>");
                String reason = session.trainingUnavailableReason(TrainingAbility.WORK_EFFICIENCY, 1);
                button.setEnabled(reason.isEmpty());
                button.setToolTipText(reason.isEmpty() ? action.description : reason);
                return;
            }
            GameSession.Effects effect = session.effects(action);
            effectLabels.get(action).setText("<html><body style='width:100px'>" + action.description
                    + "<br><br>時間 −" + effect.hours().stripTrailingZeros().toPlainString() + " 時間<br>HP " + signed(effect.hp())
                    + (effect.plun().signum() == 0 ? "" : "<br>プルン " + signed(effect.plun()))
                    + (effect.workEfficiency().signum() == 0 ? "" : "<br>労働効率 " + signed(effect.workEfficiency())) + "</body></html>");
            String reason = session.unavailableReason(action);
            button.setEnabled(reason.isEmpty());
            button.setToolTipText(reason.isEmpty() ? action.description : reason);
        });
        endDay.setEnabled(!session.isGameOver() && !session.hasPendingEncounter());
        restart.setVisible(session.isGameOver());
        if (hoveredAction != null) showActionPreview(hoveredAction);
    }

    /** 画面を閉じた際にタイマーと古い演出を破棄する。 */
    @Override
    public void removeNotify() {
        clearActionPreview();
        animations.cancel();
        super.removeNotify();
    }

    @Override
    protected void paintChildren(Graphics graphics) {
        super.paintChildren(graphics);
        hp.paintDelta(graphics, this);
        hours.paintDelta(graphics, this);
        animations.texts().paint(graphics);
    }

    /** 次の操作を受け付ける前に達成や予告を通知する。 */
    private void showNotices() {
        for (String notice : session.drainNotices()) {
            append(notice);
            if (isShowing()) JOptionPane.showMessageDialog(this, notice, "お知らせ", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    /** 直近のログが見えるよう追記する。 */
    private void append(String text) {
        log.append("\n" + text);
        log.setCaretPosition(log.getDocument().getLength());
    }

    /** 増減値に符号を付ける。 */
    private static String signed(int value) { return value > 0 ? "+" + value : String.valueOf(value); }

    /** 補正後の小数を丸めずに表示する。 */
    private static String signed(BigDecimal value) {
        return (value.signum() > 0 ? "+" : "") + value.stripTrailingZeros().toPlainString();
    }

    /** 共通の文字スタイルを適用する。 */
    private static JLabel label(String text, int size) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(Font.DIALOG, Font.PLAIN, size));
        label.setForeground(INK);
        return label;
    }

    /** 紙色のカードを作る。 */
    private static JPanel paper() {
        JPanel panel = new JPanel();
        panel.setBackground(PAPER);
        panel.setBorder(new EmptyBorder(16, 14, 16, 14));
        return panel;
    }

    /** 資源の割合と値を表示する。 */
    private static PreviewGauge meter(int max, Color color) {
        PreviewGauge meter = new PreviewGauge(max);
        meter.setForeground(color);
        meter.setStringPainted(true);
        meter.setMaximumSize(new Dimension(220, 26));
        meter.setFont(new Font(Font.DIALOG, Font.BOLD, 14));
        return meter;
    }

    /** 操作ボタンの外観をそろえる。 */
    private static JButton button(String text) {
        JButton button = new JButton(text);
        button.setFont(new Font(Font.DIALOG, Font.BOLD, 16));
        button.setBackground(BLUE);
        button.setForeground(Color.WHITE);
        button.setMargin(new Insets(10, 8, 10, 8));
        return button;
    }

    /** メインウィンドウを開く。 */
    public static void open() {
        JFrame frame = new JFrame("ぷるぷるサバイバル");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(new MainMenu());
        frame.setSize(1360, 780);
        frame.setMinimumSize(new Dimension(1280, 700));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    /** 外部画像に依存しない、窓辺のプルンの試作イラスト。 */
    private static class PlunPicture extends JPanel {
        PlunPicture() { setOpaque(false); }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.scale(getWidth() / 640.0, getHeight() / 330.0);
                g.setColor(new Color(151, 199, 214));
                g.fillRoundRect(150, 5, 340, 240, 70, 70);
                g.setColor(new Color(246, 222, 149));
                g.fillOval(375, 28, 50, 50);
                g.setColor(new Color(115, 157, 127));
                g.fillOval(130, 155, 380, 140);
                g.setColor(new Color(112, 83, 58));
                g.setStroke(new BasicStroke(12));
                g.drawRoundRect(150, 5, 340, 240, 70, 70);
                g.drawLine(320, 7, 320, 240);
                g.setColor(new Color(177, 137, 95));
                g.fillRect(0, 258, 640, 72);
                g.setColor(new Color(139, 111, 80));
                g.fillOval(208, 278, 225, 28);
                g.setPaint(new GradientPaint(0, 150, new Color(92, 195, 236), 0, 290, new Color(198, 240, 238)));
                g.fillRoundRect(220, 145, 200, 150, 135, 135);
                g.setColor(new Color(230, 252, 255));
                g.setStroke(new BasicStroke(4));
                g.drawRoundRect(220, 145, 200, 150, 135, 135);
                g.fillOval(247, 168, 38, 20);
                g.setColor(INK);
                g.fillRoundRect(285, 220, 8, 23, 8, 8);
                g.fillRoundRect(348, 220, 8, 23, 8, 8);
                g.drawArc(310, 235, 20, 13, 185, 170);
            } finally {
                g.dispose();
            }
        }
    }
}
