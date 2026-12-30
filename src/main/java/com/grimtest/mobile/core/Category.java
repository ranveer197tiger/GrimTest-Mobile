package com.grimtest.mobile.core;

public enum Category {
    COMBAT("Combat"), CRYSTAL("Crystal"), MOVEMENT("Movement"), PLAYER("Player"), VISUALS("Visuals"),
    RENDER("Render"), WORLD("World"), UTILITY("Utility"), GRIMTEST("GrimTest");

    public final String title;

    Category(String title) {
        this.title = title;
    }
}
