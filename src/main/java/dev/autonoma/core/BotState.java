package dev.autonoma.core;

/**
 * Strict HFSM states displayed cleanly in HUD & GUI.
 */
public enum BotState {
    IDLE("autonoma.state.idle", 0xFF94A3B8),
    EMERGENCY_SAFETY("autonoma.state.emergency_safety", 0xFFEF4444),
    INVENTORY_MANAGEMENT("autonoma.state.inventory_management", 0xFFF59E0B),
    TASK_CHAIN("autonoma.state.task_chain", 0xFFA78BFA),
    MINING("autonoma.state.mining", 0xFF38BDF8),
    GRINDING("autonoma.state.grinding", 0xFF34D399),
    DUMPING("autonoma.state.dumping", 0xFFFB923C),
    RESTOCKING("autonoma.state.restocking", 0xFF22D3EE),
    TRADING("autonoma.state.trading", 0xFFE879F9),
    WALKING("autonoma.state.walking", 0xFF60A5FA),
    EATING("autonoma.state.eating", 0xFFFACC15),
    PAUSED("autonoma.state.paused", 0xFFFDE047),
    MANUAL_OVERRIDE("autonoma.state.manual_override", 0xFFFB7185);

    public final String translationKey;
    public final int badgeColor;

    BotState(String translationKey, int badgeColor) {
        this.translationKey = translationKey;
        this.badgeColor = badgeColor;
    }
}
