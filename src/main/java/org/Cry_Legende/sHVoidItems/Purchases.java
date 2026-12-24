package org.Cry_Legende.sHVoidItems;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Rachats faits par chaque île, du plus récent au plus ancien : ceux des derniers jours, et un nombre maximum par île. Gardés
 * dans purchases.yml, écrit hors du fil principal et seulement quand il a changé. Chaque liste est immuable et remplacée d'un
 * bloc : l'écriture asynchrone et les menus lisent toujours une liste entière.
 */
final class Purchases {

    /**
     * Un rachat.
     *
     * @param when     heure, en secondes depuis l'epoch
     * @param player   pseudo de celui qui a racheté
     * @param item     un exemplaire de l'item
     * @param amount   quantité rachetée
     * @param price    prix payé
     * @param currency monnaie de ce prix ("item" ou "money", comme currency.type)
     */
    record Purchase(long when, String player, ItemStack item, int amount, int price, String currency) {
    }

    private final File file;
    private final Logger logger;
    private final Map<UUID, List<Purchase>> byIsland = new ConcurrentHashMap<>();
    private final AtomicBoolean dirty = new AtomicBoolean();
    private volatile boolean loaded;

    Purchases(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    /** Rachats de l'île, du plus récent au plus ancien. */
    List<Purchase> of(UUID island) {
        return byIsland.getOrDefault(island, List.of());
    }

    void add(UUID island, Purchase purchase, int max) {
        byIsland.merge(island, List.of(purchase), (old, one) -> withFirst(old, one.get(0), max));
        dirty.set(true);
    }

    /** {@code one} en tête de {@code old}, {@code max} au plus. */
    static <T> List<T> withFirst(List<T> old, T one, int max) {
        List<T> list = new ArrayList<>(Math.min(max, old.size() + 1));
        list.add(one);
        for (T previous : old) {
            if (list.size() >= Math.max(1, max)) break;
            list.add(previous);
        }
        return List.copyOf(list);
    }

    /** Oublie les rachats faits avant {@code oldest} (secondes) et ceux au-delà du nombre gardé par île. */
    void purge(long oldest, int max) {
        for (UUID island : byIsland.keySet()) {
            byIsland.computeIfPresent(island, (id, list) -> {
                List<Purchase> kept = list.stream().filter(p -> p.when() >= oldest).limit(Math.max(1, max)).toList();
                if (kept.size() == list.size()) return list;
                dirty.set(true);
                return kept.isEmpty() ? null : kept;
            });
        }
    }

    void load() {
        YamlConfiguration yaml = DataFile.load(file, logger);
        if (yaml == null) return;
        for (String key : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(key);
            if (section == null) continue;
            List<Purchase> list = new ArrayList<>();
            for (String index : section.getKeys(false)) {
                ConfigurationSection s = section.getConfigurationSection(index);
                ItemStack item = s == null ? null : s.getItemStack("item");
                if (item != null && !item.isEmpty()) {
                    list.add(new Purchase(s.getLong("when"), s.getString("player", "?"), item, s.getInt("amount", 1), s.getInt("price"),
                        s.getString("currency", "item")));
                }
            }
            list.sort((a, b) -> Long.compare(b.when(), a.when()));
            try {
                if (!list.isEmpty()) byIsland.put(UUID.fromString(key), List.copyOf(list));
            } catch (IllegalArgumentException e) {
                logger.warning(file.getName() + " : île illisible, ignorée : " + key);
            }
        }
        loaded = true;
    }

    /** Écrit le fichier s'il a changé, jamais avant qu'il ait été relu. */
    synchronized void save() {
        if (!loaded || !dirty.getAndSet(false)) return;
        YamlConfiguration yaml = new YamlConfiguration();
        byIsland.forEach((island, list) -> {
            for (int i = 0; i < list.size(); i++) {
                Purchase p = list.get(i);
                String base = island + "." + i + ".";
                yaml.set(base + "when", p.when());
                yaml.set(base + "player", p.player());
                yaml.set(base + "amount", p.amount());
                yaml.set(base + "price", p.price());
                yaml.set(base + "currency", p.currency());
                yaml.set(base + "item", p.item());
            }
        });
        // Fichier temporaire puis remplacement : un arrêt en plein milieu ne tronque pas le fichier
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            yaml.save(tmp);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            dirty.set(true);
            logger.log(Level.SEVERE, "Erreur sauvegarde " + file.getName(), e);
        }
    }
}
