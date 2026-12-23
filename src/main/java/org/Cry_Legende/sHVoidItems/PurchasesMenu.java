package org.Cry_Legende.sHVoidItems;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.UUID;

/** Page « Derniers rachats » d'une île, en lecture seule : l'île et la page montrée, fixées à l'ouverture. */
final class PurchasesMenu implements InventoryHolder {

    private final UUID island;
    private final int page;
    private final int pages;
    private final Inventory inventory;

    PurchasesMenu(UUID island, int page, int pages, Component title) {
        this.island = island;
        this.page = page;
        this.pages = pages;
        this.inventory = Bukkit.createInventory(this, VoidMenu.SIZE, title);
    }

    UUID island() {
        return island;
    }

    /** Page montrée, à partir de 1. */
    int page() {
        return page;
    }

    int pages() {
        return pages;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
