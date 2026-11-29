package pgame2.battle;

/** 戦闘前に決め、戦闘中は変更しない戦法。 */
public enum BattleStrategy {
    FIGHT("勝つまでやる"), CAUTIOUS("負けそうなら逃げる"),
    ESCAPE("最初から逃げまくる"), ABANDON_PLUN("プルンを投げ出して逃げる");
    /** 選択画面の表示名。 */
    private final String title;
    BattleStrategy(String title) { this.title = title; }
    @Override public String toString() { return title; }
}
