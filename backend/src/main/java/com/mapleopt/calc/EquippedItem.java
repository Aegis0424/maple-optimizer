package com.mapleopt.calc;

public record EquippedItem(String slot, String name, String setName, boolean lucky, Contribution contribution,
                           Long listingId) {

    public static EquippedItem current(String slot, String name, String setName, boolean lucky, Contribution c) {
        return new EquippedItem(slot, name, setName, lucky, c, null);
    }
}
