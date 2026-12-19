package pgame2.dungeon;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import pgame2.battle.*;
import pgame2.dungeon.DungeonRun.Room;
import pgame2.gameflow.GameSession;

/** 地下水路の入口・道の比較・帰還を一つのモーダル画面にまとめる。 */
public final class DungeonDialog extends JDialog {
    /** 当日の進行と精算を管理するゲーム。 */
    private final GameSession game;

    /** 閉じる操作は出発前のみ無条件に許す。 */
    public DungeonDialog(Window owner, GameSession game) {
        super(owner, "地下水路 ― 水車小屋の下で", ModalityType.APPLICATION_MODAL);
        this.game = game;
        setResizable(false);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (!game.dungeon().active() || JOptionPane.showConfirmDialog(DungeonDialog.this,
                        game.dungeon().cargo() + " PLNを持って帰りますか？", "帰還",
                        JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) leave();
            }
        });
        showMap();
        setLocationRelativeTo(owner);
    }

    /** 戦法の選び直しでも同じ配置へ戻す。 */
    private void showMap() {
        setContentPane(map(game, this::prepare, this::leave));
        pack();
    }

    /** 日替わりの全階と、次に戦える相手の予測を並べる。 */
    static JPanel map(GameSession game, Consumer<Room> select, Runnable leave) {
        DungeonRun run = game.dungeon();
        int goods = run.active() ? run.cargo() : 0;
        int total = game.getPlun() + goods;
        JPanel paper = new JPanel(new BorderLayout(0, 12));
        paper.setBackground(new Color(248, 242, 225));
        paper.setBorder(new EmptyBorder(16, 20, 16, 20));
        String story = game.conquered() ? "【踏破済】水路の見回り" : "水車が止まった！  荷物を集めて奥の水門を開けよう";
        JLabel header = new JLabel("<html><b>地下水路　" + story + "</b><br>残り " + game.getHours()
                + "時間　通常HP " + game.getHp() + " / " + game.getMaxHp() + "　所持 " + game.getPlun()
                + " PLN　荷物 " + goods + " PLN　今帰れば " + total + " PLN　生活費 " + game.getLivingCost() + " PLN</html>");
        header.setFont(header.getFont().deriveFont(16f));
        paper.add(header, BorderLayout.NORTH);
        JPanel paths = new JPanel(new GridLayout(0, 1, 0, 6));
        paths.setOpaque(false);
        String reason = game.dungeonUnavailableReason();
        int floor = run.active() ? run.floor() : 1;
        for (Room room : Room.values()) {
            var encounter = game.previewDungeon(room);
            var foe = encounter.enemy().fighter();
            var stats = foe.stats();
            boolean current = room.floor == floor;
            JPanel row = new JPanel(new BorderLayout(12, 0));
            row.setBackground(current ? new Color(220, 238, 234) : new Color(255, 253, 246));
            row.setBorder(new EmptyBorder(5, 10, 5, 10));
            row.add(new JLabel(BattleArtwork.icon(encounter.enemy().imageName(), 86, 86)), BorderLayout.WEST);
            JLabel info = new JLabel("<html><b>" + room.floor + "階　" + room.title + "　＋" + room.reward
                    + " PLN　／　2時間</b><br>" + foe.name() + "　戦闘HP " + foe.maxBattleHp()
                    + "　特殊能力 " + foe.abilities().description() + "<br>攻撃力 " + stats.attack() + "　防御力 "
                    + stats.defense() + "　タフさ " + stats.toughness() + "　素早さ " + stats.speed() + "</html>");
            info.setFont(info.getFont().deriveFont(14f));
            row.add(info, BorderLayout.CENTER);
            if (current && encounter.canChoose(BattleStrategy.FIGHT)) {
                var expression = BattlePrediction.simulate(encounter, BattleStrategy.FIGHT).expression();
                JPanel choice = new JPanel(new BorderLayout(8, 0));
                choice.setOpaque(false);
                JLabel face = new JLabel(expression.toString(), BattleArtwork.icon(
                        BattleArtwork.expressionPath(expression), 62, 62), SwingConstants.CENTER);
                face.setVerticalTextPosition(SwingConstants.BOTTOM);
                face.setHorizontalTextPosition(SwingConstants.CENTER);
                choice.add(face, BorderLayout.WEST);
                JButton choose = new JButton(room.title + "の戦法を選ぶ");
                choose.setEnabled(reason.isEmpty());
                choose.addActionListener(event -> select.accept(room));
                JPanel options = new JPanel(new GridLayout(2, 1));
                options.setOpaque(false);
                options.add(new JLabel("勝って帰れば " + (total + room.reward) + " PLN", SwingConstants.CENTER));
                options.add(choose);
                choice.add(options, BorderLayout.CENTER);
                row.add(choice, BorderLayout.EAST);
            } else {
                row.add(new JLabel(room.floor < floor ? "選択終了" : room.floor == 2 ? "どちらか一方を選択" : room == Room.GATE ? "水門の番人" : ""), BorderLayout.EAST);
            }
            paths.add(row);
        }
        paper.add(paths, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(14, 0));
        footer.setOpaque(false);
        int after = game.previewDungeon(Room.CELLAR).player().normalHpAfter(0, game.getMaxHp());
        String risk = after == 0 ? "通常HP 0・荷物全損・ゲームオーバー" : "通常HP " + after + "・持ち帰り " + goods / 2 + " PLN";
        footer.add(new JLabel("<html>" + (reason.isEmpty() ? "表情は「勝つまでやる」の予測です。戦闘開始まで消費なし。" : reason)
                + "<br>敗北時　" + risk + "　／　逃走・引き分けは荷物を全て持ち帰ります。</html>"));
        JButton back = new JButton(run.active() ? goods + " PLNを持って帰る" : "町に戻る");
        back.addActionListener(event -> leave.run());
        footer.add(back, BorderLayout.EAST);
        paper.add(footer, BorderLayout.SOUTH);
        return paper;
    }

    /** 確定するまで戦法と道を変更できる。 */
    private void prepare(Room room) {
        setContentPane(new BattlePreparationPanel(game.previewDungeon(room), game.getPlun(),
                strategy -> fight(room, strategy), this::showMap));
        pack();
    }

    /** 本体の観戦・勝敗処理を使い、戦闘後の荷物を表示する。 */
    private void fight(Room room, BattleStrategy strategy) {
        boolean clearedBefore = game.conquered();
        game.startDungeonBattle(room, strategy);
        new BattleDialog(this, game.getPendingBattle(), game.getPendingEncounter().enemy(),
                room == Room.GATE ? "gate.png" : "background.png").setVisible(true);
        game.confirmBattleResult();
        if (game.dungeon().finished()) {
            finish(game.getBattleMessage(), !clearedBefore && game.conquered());
        } else {
            JOptionPane.showMessageDialog(this, game.getBattleMessage(), room.title, JOptionPane.PLAIN_MESSAGE);
            showMap();
        }
    }

    /** 入口のキャンセルと道中での自主帰還を区別する。 */
    private void leave() {
        if (!game.dungeon().active()) {
            dispose();
            return;
        }
        game.returnFromDungeon();
        finish("", false);
    }

    /** 精算済みの結果のみを読み、初踏破時は水車の一枚絵を添える。 */
    private void finish(String result, boolean first) {
        String text = (first ? "水車がまた回り始めた！　【地下水路 踏破】\n" : "")
                + (result.isEmpty() ? "" : result + "\n") + game.dungeonSummary();
        Object content = first ? new Object[] { BattleArtwork.icon("mill.png", 630, 420), text } : text;
        JOptionPane.showMessageDialog(this, content, "探索結果", JOptionPane.PLAIN_MESSAGE);
        dispose();
    }
}
