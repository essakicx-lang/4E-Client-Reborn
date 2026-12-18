package dev.xenon.reborn.module;

public enum Category {
    COMBAT("Combat", "combat"),
    UTILITIES("Utilities", "utilities"),
    RENDER("Render", "render"),
    VISUALS("Visuals", "visuals"),
    WORLD("World", "world"),
    HUD("HUD", "hud"),
    BASEFINDING("Basefinding", "basefinding"),
    DONUT("Donut", "donut"),
    XENON_PLUS("Client", "xenonplus");

    public final String display;
    public final String icon;
    Category(String display, String icon) { this.display = display; this.icon = icon; }
}
