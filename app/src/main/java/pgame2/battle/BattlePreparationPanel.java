package pgame2.battle;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.EnumMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** 敵情報を公開し、予測を確認してから戦法を確定する画面。 */
public final class BattlePreparationPanel extends JPanel {
    /** 選択中も変化しない遭遇と所持金。 */
    private final BattleEncounter encounter;
    private final int plun;
    /** 戦法ごとに一度計算した予測。 */
    private final EnumMap<BattleStrategy, BattlePrediction> predictions = new EnumMap<>(BattleStrategy.class);
    /** 表情イラストと説明を表示する固定領域。 */
    private final JLabel expression = new JLabel("予測中…", SwingConstants.CENTER);
    /** 切り替え時に画像を再縮小しないための表情アイコン。 */
    private final EnumMap<BattlePrediction.Expression, ImageIcon> expressionIcons = new EnumMap<>(BattlePrediction.Expression.class);
    /** 選択した戦法の説明。 */
    private final JLabel explanation = new JLabel();
    /** 戦法確定ボタン。 */
    private final JButton start = new JButton("この戦法で進む");
    /** 本番開始まで保持する選択。 */
    private BattleStrategy selected;
    /** UIを止めずに予測をまとめて計算する処理。 */
    private final SwingWorker<EnumMap<BattleStrategy, BattlePrediction>, Void> worker;

    /** 敵の肖像と、予測に応じて切り替わる主人公の表情を表示する。 */
    public BattlePreparationPanel(BattleEncounter encounter, int plun, Consumer<BattleStrategy> confirm) {
        this(encounter, plun, confirm, null);
    }

    /** 探索ではプルン放棄の代わりに道の選び直しを許可する。 */
    public BattlePreparationPanel(BattleEncounter encounter, int plun, Consumer<BattleStrategy> confirm, Runnable back) {
        super(new BorderLayout(18, 18));
        this.encounter = encounter;
        this.plun = plun;
        setBorder(new EmptyBorder(20, 20, 20, 20));
        setBackground(new Color(250, 246, 230));
        setPreferredSize(new Dimension(820, 550));
        var foe = encounter.enemy().fighter();
        var stats = foe.stats();
        JLabel details = new JLabel("<html><h2>" + foe.name() + "に遭遇！</h2>"
                + encounter.enemy().description() + "<br><br>危険度 " + encounter.enemy().danger()
                + "　戦闘HP " + foe.maxBattleHp() + "<br>攻撃力 " + stats.attack()
                + "　防御力 " + stats.defense() + "　タフさ " + stats.toughness() + "　素早さ " + stats.speed()
                + "<br>特殊能力：" + foe.abilities().description() + "<br><br>主人公の戦闘HP "
                + encounter.player().maxBattleHp() + "　通常HP " + encounter.player().normalHp() + " / "
                + encounter.normalMaxHp() + "<br>敗北時のみ通常最大HPの半分を失います。</html>");
        JPanel information = new JPanel(new BorderLayout(16, 0));
        information.setOpaque(false);
        information.add(details, BorderLayout.CENTER);
        JLabel portrait = new JLabel("", BattleArtwork.icon(encounter.enemy().imageName(), 150, 150), SwingConstants.CENTER);
        portrait.setPreferredSize(new Dimension(160, 160));
        portrait.getAccessibleContext().setAccessibleName(foe.name());
        information.add(portrait, BorderLayout.EAST);
        add(information, BorderLayout.NORTH);
        JPanel middle = new JPanel(new BorderLayout(18, 0));
        middle.setOpaque(false);
        JPanel strategies = new JPanel(new GridLayout(4, 1, 0, 8));
        strategies.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        selected = encounter.canChoose(BattleStrategy.FIGHT) ? BattleStrategy.FIGHT : BattleStrategy.ABANDON_PLUN;
        for (BattleStrategy strategy : BattleStrategy.values()) {
            if (back != null && strategy == BattleStrategy.ABANDON_PLUN) continue;
            JRadioButton button = new JRadioButton(strategy.toString());
            button.setOpaque(false);
            button.setEnabled(encounter.canChoose(strategy));
            button.setSelected(strategy == selected);
            button.addActionListener(event -> { selected = strategy; updateSelection(); });
            group.add(button);
            strategies.add(button);
        }
        if (back != null) {
            JButton cancel = new JButton("道の選択に戻る");
            cancel.addActionListener(event -> back.run());
            strategies.add(cancel);
            start.setText("2時間使って戦う");
        }
        middle.add(strategies, BorderLayout.CENTER);
        expression.setPreferredSize(new Dimension(240, 210));
        expression.setBorder(BorderFactory.createTitledBorder("戦闘予測・表情"));
        expression.setHorizontalTextPosition(SwingConstants.CENTER);
        expression.setVerticalTextPosition(SwingConstants.BOTTOM);
        for (var value : BattlePrediction.Expression.values())
            expressionIcons.put(value, BattleArtwork.icon(BattleArtwork.expressionPath(value), 160, 160));
        middle.add(expression, BorderLayout.EAST);
        add(middle, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(12, 12));
        bottom.setOpaque(false);
        explanation.setPreferredSize(new Dimension(0, 65));
        bottom.add(explanation, BorderLayout.CENTER);
        start.addActionListener(event -> { start.setEnabled(false); confirm.accept(selected); });
        bottom.add(start, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);
        predictions.put(BattleStrategy.ABANDON_PLUN, new BattlePrediction(0, BattlePrediction.Expression.RELAXED));
        updateSelection();
        worker = new SwingWorker<>() {
            @Override protected EnumMap<BattleStrategy, BattlePrediction> doInBackground() {
                var values = new EnumMap<BattleStrategy, BattlePrediction>(BattleStrategy.class);
                for (BattleStrategy strategy : BattleStrategy.values()) {
                    if (isCancelled()) break;
                    if (encounter.canChoose(strategy)) values.put(strategy, BattlePrediction.simulate(encounter, strategy));
                }
                return values;
            }
            @Override protected void done() {
                try {
                    if (isCancelled()) return;
                    predictions.putAll(get());
                    updateSelection();
                } catch (CancellationException exception) {
                    expression.setText("予測を中止しました");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showPredictionFailure(exception);
                } catch (ExecutionException exception) {
                    showPredictionFailure(exception.getCause());
                }
            }
        };
        worker.execute();
    }

    /** 選択に応じた説明と予測段階を、枠の寸法を変えずに更新する。 */
    private void updateSelection() {
        String text = switch (selected) {
            case FIGHT -> "決着するまで攻撃を続けます。";
            case CAUTIOUS -> "行動開始時に戦闘HPが30%以下なら逃走へ移行します。" + escapeDescription();
            case ESCAPE -> "最初の行動から逃走します。" + escapeDescription();
            case ABANDON_PLUN -> (plun - BattleStrategy.plunAfterAvoidance(plun)) + " PLNを放棄して回避します。残り " + BattleStrategy.plunAfterAvoidance(plun) + " PLN。HP損失なし。";
        };
        if (encounter.player().stats().toughness() == 0) text += " タフさ0のため戦闘はできません。";
        explanation.setText("<html>" + text + "</html>");
        BattlePrediction prediction = predictions.get(selected);
        expression.setIcon(prediction == null ? null : expressionIcons.get(prediction.expression()));
        expression.setText(prediction == null ? "予測中…" : prediction.expression().toString());
        start.setEnabled(prediction != null);
    }

    /** 本番と同じ算出式で、遭遇した敵に対する逃走成功率を示す。 */
    private String escapeDescription() {
        int chance = encounter.player().stats().escapeChanceAgainst(encounter.enemy().fighter().stats());
        return "成功率" + chance + "%（素早さの差、最低1%・最大100%）。5回失敗後の6回目は確定成功。";
    }

    /** 予測失敗を利用者と診断ログの両方へ知らせる。 */
    private void showPredictionFailure(Throwable exception) {
        System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR, "戦闘予測に失敗しました", exception);
        expression.setText("予測に失敗しました");
        start.setEnabled(true);
    }

    /** 閉じた画面の計算結果を反映しない。 */
    @Override public void removeNotify() {
        worker.cancel(true);
        super.removeNotify();
    }
}
