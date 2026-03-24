package dev.davide.llmvillager.actions;

public record VillagerAction(String tool, String argument, String thought) {
    public static final String MOVE_TO = "move_to";
    public static final String MINE_BLOCK = "mine_block";
    public static final String PICK_UP = "pick_up";
    public static final String ATTACK = "attack";
    public static final String FLEE = "flee";
    public static final String SPEAK = "speak";
    public static final String CRAFT = "craft";
    public static final String WAIT = "wait";
    public static final String REMEMBER = "remember";
}
