package org.Cry_Legende.sHVoidItems;

import com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI;
import com.bgsoftware.superiorskyblock.api.island.Island;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.Cry_Legende.sHVoidItems.give.InventoryGiver;
import org.Cry_Legende.sHVoidItems.give.ItemGiver;
import org.Cry_Legende.sHVoidItems.give.PagesGiver;
import org.Cry_Legende.sHVoidItems.stack.StackAmounts;
import org.Cry_Legende.sHVoidItems.stack.WildStackerAmounts;
import org.Cry_Legende.sHVoidItems.utils.ActionLog;
import org.Cry_Legende.socle.Ecriture;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.NomsJeu;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.stream.Collectors;

public class SHVoidItems extends JavaPlugin implements Listener, TabExecutor {

    // /shvoiditems : sous-commande -> permission (shvoiditems.admin est le parent de toutes)
    private static final Map<String, String> ADMIN_SUBCOMMANDS = Map.of(
        "view", "shvoiditems.admin.view",
        "reload", "shvoiditems.admin.reload");
    private static final List<String> ADMIN_ORDER = List.of("view", "reload");
    // Ligne de 'lore' remplacée par le lore d'origine de l'item
    private static final String ORIGINAL_LORE = "%lore%";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    // Sections de config.yml propres au serveur (prix par matériau, boutons du menu) : le jar n'y ajoute rien
    private static final String[] CONTENUS_CONFIG = {"custom", "menu.items"};

    private Economy economy;
    private final Map<UUID, Map<String, TrackedItem>> islandsItems = new ConcurrentHashMap<>();
    // Un exemplaire -> la clé de son entrée, pour cumuler sans comparer l'item à tous ceux de l'île
    private final Map<UUID, Map<ItemStack, String>> keysByTemplate = new ConcurrentHashMap<>();
    private File dataFile;
    private NamespacedKey itemIdKey;
    // data.yml n'est réécrit que si quelque chose a changé, et jamais avant d'avoir été relu
    private final AtomicBoolean dirty = new AtomicBoolean();
    private volatile boolean dataLoaded;

    // Réglages lus dans config.yml et messages.yml : remplacés tous ensemble par /shvoiditems reload, et lus par les
    // threads des mondes (chute dans le vide) comme par la sauvegarde asynchrone
    private volatile String menuTitle;
    private volatile int itemsPerPage;
    private volatile Map<String, MenuItemDef> menuItems;
    private volatile String currencyType;
    private volatile Material currencyItem;
    private volatile long defaultExpireSeconds;
    private volatile double defaultPrice;
    private volatile Map<Material, Double> customPrices;
    // Sons de la charte : rachat = validation, refus = refus, changement de page et retour = navigation (null = aucun)
    private volatile Tone buyTone;
    private volatile Tone denyTone;
    private volatile Tone navTone;
    private volatile Set<Material> blacklist;
    private volatile Map<String, String> messages;
    private volatile String countdownFormat;
    private volatile List<String> loreTemplate;
    private volatile double margin;
    private volatile String purchaseLogFile;
    private volatile String purchaseLogFormat;
    // Page « Derniers rachats » : ses réglages et les rachats de chaque île
    private volatile History history;
    private Purchases purchases;
    // Tâches planifiées, reprogrammées par le rechargement avec les périodes de config.yml
    private BukkitTask saveTask;
    private BukkitTask purgeTask;
    private BukkitTask refreshTask;

    // Quantité réelle des piles au sol : celle de l'entité, ou celle de WildStacker quand il est là
    private StackAmounts stackAmounts = (item, visible) -> visible;
    // Remise des items rachetés : l'inventaire porté, ou toutes les pages du joueur avec SHInventoryPages
    private ItemGiver giver = new InventoryGiver();
    // Réglages de config.yml, complétés par les options nouvelles du jar
    private volatile YamlConfiguration config = new YamlConfiguration();

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        itemIdKey = new NamespacedKey(this, "void_item_id");
        try {
            config = FichierConfig.charger(this, "config.yml", CONTENUS_CONFIG);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml illisible, valeurs du jar utilisées : " + shortError(e));
            config = jarFile("config.yml");
        }
        FileConfiguration cfg = getConfig();
        applySettings(cfg, loadMessages());
        if (!setupEconomy()) return;
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("void")).setExecutor(this);
        Objects.requireNonNull(getCommand("shvoiditems")).setExecutor(this);
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) saveResource("data.yml", false);
        loadData();
        purchases = new Purchases(new File(getDataFolder(), "purchases.yml"), getLogger());
        purchases.load();
        enableStackAmounts();
        enableGiver();
        scheduleTasks(cfg);
    }

    /** (Re)programme la sauvegarde, la purge et le rafraîchissement des menus avec les périodes de config.yml. */
    private void scheduleTasks(FileConfiguration cfg) {
        for (BukkitTask task : new BukkitTask[]{saveTask, purgeTask, refreshTask}) {
            if (task != null) task.cancel();
        }
        long saveTicks = Math.max(1, cfg.getLong("data.save-seconds", 60)) * 20L;
        long expireTicks = Math.max(1, cfg.getLong("data.expire-check-seconds", 60)) * 20L;
        long refreshTicks = Math.max(1, cfg.getLong("menu.refresh-ticks", 20));
        saveTask = getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
            saveData();
            purchases.save();
        }, saveTicks, saveTicks);
        purgeTask = getServer().getScheduler().runTaskTimerAsynchronously(this, this::purgeExpired, 0, expireTicks);
        refreshTask = getServer().getScheduler().runTaskTimer(this, this::refreshMenus, refreshTicks, refreshTicks);
    }

    @Override
    public void onDisable() {
        saveData();
        if (purchases != null) purchases.save();
        // Une fois les écouteurs retirés, un menu resté ouvert ne serait plus protégé
        for (Player viewer : getServer().getOnlinePlayers()) {
            if (menuOf(viewer) != null || purchasesMenuOf(viewer) != null) viewer.closeInventory();
        }
    }

    /** Lit les quantités réelles des piles avec WildStacker, s'il est activé : sa classe n'est chargée qu'ici. */
    private void enableStackAmounts() {
        if (!getServer().getPluginManager().isPluginEnabled("WildStacker")) return;
        try {
            stackAmounts = WildStackerAmounts.open();
            getLogger().info("WildStacker détecté : la quantité réelle des piles d'items est lue avec son API.");
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.SEVERE, "WildStacker présent mais inutilisable, quantité des entités utilisée : " + e);
        }
    }

    /** Range les items rachetés dans toutes les pages du joueur avec SHInventoryPages, s'il est activé. */
    private void enableGiver() {
        if (!getServer().getPluginManager().isPluginEnabled("SHInventoryPages")) return;
        try {
            giver = PagesGiver.open();
            getLogger().info("SHInventoryPages détecté : les items rachetés sont rangés dans toutes les pages du joueur.");
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.SEVERE, "SHInventoryPages présent mais inutilisable, inventaire porté seul utilisé : " + e);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("shvoiditems")) {
            adminCommand(sender, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "player-only");
            return true;
        }
        if (args.length > 1) return false;

        try {
            if (args.length == 0) {
                openOwnMenu(player);
            } else {
                // Ancienne forme /void <joueur> : même effet que /shvoiditems view <joueur>
                openMenuOf(player, args[0]);
            }
        } catch (Exception e) {
            send(player, "internal-error");
            getLogger().log(Level.SEVERE, "Erreur lors de l'exécution de /" + label + " avec l'argument " + Arrays.toString(args), e);
        }
        return true;
    }

    /** /shvoiditems view|reload : chaque sous-commande a sa permission, la console peut recharger. */
    private void adminCommand(CommandSender sender, String[] args) {
        List<String> allowed = allowedSubcommands(sender);
        if (allowed.isEmpty()) {
            send(sender, "no-permission");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!allowed.contains(sub)) {
            send(sender, "usage", "{subcommands}", String.join("|", allowed));
            return;
        }
        switch (sub) {
            case "view" -> {
                if (!(sender instanceof Player viewer)) {
                    send(sender, "player-only");
                } else if (args.length != 2) {
                    send(sender, "usage", "{subcommands}", String.join("|", allowed));
                } else {
                    try {
                        openMenuOf(viewer, args[1]);
                    } catch (Exception e) {
                        send(viewer, "internal-error");
                        getLogger().log(Level.SEVERE, "Erreur lors de /shvoiditems view " + args[1], e);
                    }
                }
            }
            case "reload" -> reload(sender);
            default -> send(sender, "usage", "{subcommands}", String.join("|", allowed));
        }
    }

    /** Sous-commandes de /shvoiditems que l'expéditeur a le droit d'utiliser. */
    private List<String> allowedSubcommands(CommandSender sender) {
        return ADMIN_ORDER.stream().filter(sub -> sender.hasPermission(ADMIN_SUBCOMMANDS.get(sub))).toList();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String start = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        if (command.getName().equalsIgnoreCase("shvoiditems")) {
            List<String> allowed = allowedSubcommands(sender);
            if (args.length == 1) return allowed.stream().filter(sub -> sub.startsWith(start)).toList();
            if (args.length != 2 || !allowed.contains("view") || !args[0].equalsIgnoreCase("view")) return List.of();
            return visiblePlayers(sender, start);
        }
        if (args.length != 1 || !sender.hasPermission(ADMIN_SUBCOMMANDS.get("view"))) return List.of();
        return visiblePlayers(sender, start);
    }

    /** Noms des joueurs en ligne que l'expéditeur peut voir, commençant par {@code start}. */
    private List<String> visiblePlayers(CommandSender sender, String start) {
        return getServer().getOnlinePlayers().stream()
            .filter(target -> !(sender instanceof Player viewer) || viewer.canSee(target))
            .map(Player::getName)
            .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(start))
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .toList();
    }

    /**
     * /shvoiditems reload : relit config.yml et messages.yml. Les deux fichiers sont lus avant que quoi que ce soit change :
     * une erreur YAML garde la configuration en place. data.yml n'est jamais relu.
     */
    private void reload(CommandSender sender) {
        YamlConfiguration config;
        YamlConfiguration messageFile;
        try {
            config = FichierConfig.charger(this, "config.yml", CONTENUS_CONFIG);
        } catch (IOException | InvalidConfigurationException e) {
            send(sender, "reload-error", "{file}", "config.yml", "{error}", shortError(e));
            return;
        }
        try {
            messageFile = FichierConfig.charger(this, "messages.yml");
        } catch (IOException | InvalidConfigurationException e) {
            send(sender, "reload-error", "{file}", "messages.yml", "{error}", shortError(e));
            return;
        }
        this.config = config;
        applySettings(config, readMessages(messageFile));
        scheduleTasks(config);
        // Le titre et les boutons d'un menu ouvert viennent de la configuration : on le rouvre avec la nouvelle
        for (Player viewer : getServer().getOnlinePlayers()) {
            VoidMenu menu = menuOf(viewer);
            if (menu != null) openMenu(viewer, menu.island(), menu.page());
            PurchasesMenu bought = purchasesMenuOf(viewer);
            if (bought != null) openPurchases(viewer, bought.island(), bought.page());
        }
        send(sender, "reload-done");
        getLogger().info("Configuration rechargée par " + sender.getName());
    }

    @Override
    public FileConfiguration getConfig() {
        return config;
    }

    /** Fichier du jar seul. */
    private YamlConfiguration jarFile(String name) {
        try (Reader in = new InputStreamReader(Objects.requireNonNull(getResource(name)), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(in);
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.WARNING, name + " de référence illisible : " + e.getMessage());
            return new YamlConfiguration();
        }
    }

    /** Message d'erreur YAML sur une ligne, sans les '&' qui seraient lus comme des codes couleur. */
    private static String shortError(Exception e) {
        // FichierConfig met le nom du fichier devant l'erreur : l'erreur d'origine est dans la cause
        Throwable shown = e.getCause() instanceof InvalidConfigurationException cause ? cause : e;
        String text = String.valueOf(shown.getMessage()).replace("&", "").replaceAll("\\s+", " ").trim();
        return text.length() > 220 ? text.substring(0, 220) + "..." : text;
    }

    private boolean setupEconomy() {
        RegisteredServiceProvider<Economy> rsp = getServer().getPluginManager().getPlugin("Vault") == null
            ? null : getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null || (economy = rsp.getProvider()) == null) {
            getLogger().severe("Vault ou provider introuvable !");
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        return true;
    }

    /**
     * Lit les réglages de config.yml et les textes, puis les publie d'un bloc : les threads des mondes et la sauvegarde
     * asynchrone lisent ces champs pendant un rechargement.
     */
    private void applySettings(FileConfiguration cfg, Map<String, String> loadedMessages) {
        String title = cfg.getString("menu.title", "");
        int perPage = Math.min(VoidMenu.SIZE, Math.max(1, cfg.getInt("menu.items-per-page", 45)));
        Map<String, MenuItemDef> items = loadMenuItems(section(cfg, "menu.items"));
        String currency = cfg.getString("currency.type", "").trim().toLowerCase(Locale.ROOT);
        Material currencyMaterial = NomsJeu.materiau(cfg.getString("currency.item"), getLogger(), "config.yml, currency.item");
        if (!currency.equals("money") && !(currency.equals("item") && currencyMaterial != null)) {
            getLogger().severe("config.yml, currency : aucun rachat possible, type doit être « item » (avec un objet du jeu dans item) ou « money ».");
        }
        double usualPrice = price(cfg, "defaults.price", "defaults.price", 1);
        Map<Material, Double> prices = new EnumMap<>(Material.class);
        ConfigurationSection custom = section(cfg, "custom");
        if (custom != null) {
            for (String k : custom.getKeys(false)) {
                Material material = NomsJeu.materiau(k, getLogger(), "config.yml, custom");
                if (material != null) prices.put(material, price(custom, k + ".price", "custom." + k + ".price", usualPrice));
            }
        }
        Tone buy = tone(cfg, "options.buy-sound", "entity.experience_orb.pickup", 0.35, 1.2);
        Tone deny = tone(cfg, "options.refus-sound", "entity.villager.no", 0.6, 1.0);
        Tone nav = tone(cfg, "options.nav-sound", "item.book.page_turn", 0.8, 1.0);
        History pageHistory = loadHistory(cfg);

        menuTitle = title;
        itemsPerPage = perPage;
        menuItems = items;
        currencyType = currency;
        currencyItem = currencyMaterial;
        defaultExpireSeconds = cfg.getLong("defaults.expire-seconds", 86400L);
        defaultPrice = usualPrice;
        customPrices = prices;
        buyTone = buy;
        denyTone = deny;
        navTone = nav;
        history = pageHistory;
        blacklist = cfg.getStringList("blacklist").stream().map(name -> NomsJeu.materiau(name, getLogger(), "config.yml, blacklist"))
            .filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
        messages = loadedMessages;
        countdownFormat = cfg.getString("countdown-format", "");
        loreTemplate = List.copyOf(cfg.getStringList("lore"));
        margin = cfg.getDouble("void-margin", 3D);
        purchaseLogFile = cfg.getString("logs.purchase.file", "rachats");
        purchaseLogFormat = cfg.getString("logs.purchase.format", "%player% -> rachète %amount% %item% (%price% éclats d'écho)");
    }

    /** Section aux clés libres telle que le staff l'a écrite ; absente du fichier (retirée ou mal nommée), celle du jar. */
    private static ConfigurationSection section(FileConfiguration cfg, String path) {
        ConfigurationSection jar = cfg.getDefaults();
        return cfg.contains(path, true) || jar == null ? cfg.getConfigurationSection(path) : jar.getConfigurationSection(path);
    }

    /** Un prix de config.yml. Absent, illisible ou négatif, c'est {@code fallback} et la console le dit : jamais gratuit par erreur. */
    private double price(ConfigurationSection section, String key, String path, double fallback) {
        Object value = section.get(key);
        if (value instanceof Number number && number.doubleValue() >= 0 && number.doubleValue() < Integer.MAX_VALUE) return number.doubleValue();
        getLogger().warning("config.yml, " + path + " : nombre attendu, « " + value + " » lu. " + fallback + " s'applique en attendant.");
        return fallback;
    }

    private Map<String, MenuItemDef> loadMenuItems(ConfigurationSection section) {
        Map<String, MenuItemDef> defs = new HashMap<>();
        if (section == null) return defs;
        for (String key : section.getKeys(false)) {
            ConfigurationSection s = section.getConfigurationSection(key);
            MenuItemDef def = s == null ? null : menuItem("menu.items." + key, s);
            if (def != null) defs.put(key, def);
        }
        return defs;
    }

    /** Un bouton de config.yml, ou null (et un avertissement) si son matériau ou son emplacement est invalide. */
    private MenuItemDef menuItem(String path, ConfigurationSection s) {
        Material material = Material.matchMaterial(s.getString("material", ""));
        int slot = s.getInt("slot");
        if (material == null || material.isAir() || slot < 0 || slot >= VoidMenu.SIZE) {
            getLogger().warning(path + " ignoré : matériau ou slot invalide.");
            return null;
        }
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        meta.displayName(itemText(s.getString("display-name", "")));
        List<Component> lore = s.getStringList("lore").stream().map(SHVoidItems::itemText).toList();
        if (!lore.isEmpty()) meta.lore(lore);
        icon.setItemMeta(meta);
        return new MenuItemDef(icon, slot, s.getString("command"));
    }

    /** Réglages de la page « Derniers rachats ». Un slot à -1 retire son bouton du menu. */
    private History loadHistory(FileConfiguration cfg) {
        DateTimeFormatter format;
        try {
            format = DateTimeFormatter.ofPattern(cfg.getString("history.date-format", "dd/MM 'à' HH:mm"), Locale.FRANCE);
        } catch (IllegalArgumentException e) {
            getLogger().warning("history.date-format invalide, dd/MM 'à' HH:mm utilisé : " + e.getMessage());
            format = DateTimeFormatter.ofPattern("dd/MM 'à' HH:mm", Locale.FRANCE);
        }
        Map<String, MenuItemDef> buttons = new HashMap<>();
        for (String key : List.of("button", "back", "empty")) {
            ConfigurationSection s = cfg.getConfigurationSection("history." + key);
            MenuItemDef def = s == null || s.getInt("slot") == -1 ? null : menuItem("history." + key, s);
            if (def != null) buttons.put(key, def);
        }
        return new History(Math.max(1, cfg.getInt("history.keep-days", 30)), Math.max(1, cfg.getInt("history.max-per-island", 200)),
            cfg.getString("history.title", ""), format, cfg.getString("history.price-one", ""), cfg.getString("history.price-many", ""),
            cfg.getString("history.price-money", ""), List.copyOf(cfg.getStringList("history.lore")), buttons);
    }

    private Map<String, String> loadMessages() {
        try {
            return readMessages(FichierConfig.charger(this, "messages.yml"));
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "messages.yml illisible, textes du jar utilisés : " + shortError(e));
            return readMessages(new YamlConfiguration());
        }
    }

    /** Textes de messages.yml, avec la valeur du jar pour ceux qu'il n'a pas. */
    private Map<String, String> readMessages(YamlConfiguration file) {
        Map<String, String> loaded = new HashMap<>();
        for (String key : file.getKeys(false)) {
            String text = file.getString(key);
            if (text != null) loaded.put(key, text);
        }
        // Les textes absents d'un messages.yml plus ancien prennent la valeur du jar
        try (Reader defaults = new InputStreamReader(Objects.requireNonNull(getResource("messages.yml")), StandardCharsets.UTF_8)) {
            YamlConfiguration jarMessages = YamlConfiguration.loadConfiguration(defaults);
            for (String key : jarMessages.getKeys(false)) {
                String text = jarMessages.getString(key);
                if (text != null) loaded.putIfAbsent(key, text);
            }
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.WARNING, "messages.yml de référence illisible : " + e.getMessage());
        }
        return loaded;
    }

    private void loadData() {
        YamlConfiguration yaml = DataFile.load(dataFile, getLogger());
        if (yaml == null) return;
        for (String islandKey : yaml.getKeys(false)) {
            UUID island;
            try {
                island = UUID.fromString(islandKey);
            } catch (IllegalArgumentException e) {
                getLogger().warning("data.yml : île illisible, ignorée : " + islandKey);
                continue;
            }
            Map<String, TrackedItem> map = new ConcurrentHashMap<>();
            ConfigurationSection islandSection = yaml.getConfigurationSection(islandKey);
            if (islandSection != null) {
                for (String key : islandSection.getKeys(false)) {
                    String base = islandKey + "." + key;
                    ItemStack template = yaml.getItemStack(base + ".template");
                    if (template != null) {
                        Double price = yaml.contains(base + ".price") ? Math.max(0, yaml.getDouble(base + ".price")) : null;
                        map.put(key, new TrackedItem(key, template, yaml.getInt(base + ".amount"), yaml.getLong(base + ".expireAt"), price));
                        if (price == null) keysByTemplate.computeIfAbsent(island, k -> new ConcurrentHashMap<>()).put(template.asOne(), key);
                    }
                }
            }
            islandsItems.put(island, map);
        }
        dataLoaded = true;
    }

    private synchronized void saveData() {
        // Rien n'a changé depuis la dernière écriture, ou data.yml n'a pas encore été relu : on n'y touche pas
        if (!dataLoaded || !dirty.getAndSet(false)) return;
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            islandsItems.forEach((id, map) -> map.forEach((k, item) -> {
                String base = id + "." + k;
                yaml.set(base + ".template", item.template());
                yaml.set(base + ".amount", item.amount());
                yaml.set(base + ".expireAt", item.expireAt());
                yaml.set(base + ".price", item.price());
            }));
            Ecriture.ecrire(dataFile.toPath(), yaml.saveToString());
        } catch (IOException e) {
            dirty.set(true);
            getLogger().log(Level.SEVERE, "Erreur sauvegarde data.yml", e);
        }
    }

    /** Retire les items expirés. */
    private void purgeExpired() {
        long now = System.currentTimeMillis() / 1000L;
        islandsItems.forEach((id, map) -> {
            if (map.values().removeIf(item -> item.expireAt() <= now)) dirty.set(true);
            Map<ItemStack, String> keys = keysByTemplate.get(id);
            if (keys != null) keys.values().removeIf(key -> !map.containsKey(key));
        });
        History kept = history;
        purchases.purge(now - kept.keepDays() * 86400L, kept.max());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Items tombés dans le vide
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Île à laquelle appartient un point, marge comprise : celle qui contient le point, sinon celle qui contient l'un des
     * quatre points décalés de la marge en X et en Z (les îles sont assez éloignées pour qu'il n'y en ait qu'une).
     */
    private Island islandAround(Location loc) {
        Island island = SuperiorSkyblockAPI.getIslandAt(loc);
        if (island != null || margin <= 0) return island;
        World world = loc.getWorld();
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                island = SuperiorSkyblockAPI.getIslandAt(new Location(world, loc.getX() + dx * margin, loc.getY(), loc.getZ() + dz * margin));
                if (island != null) return island;
            }
        }
        return null;
    }

    /**
     * Un item sort du monde par le bas : seul OUT_OF_WORLD est un vrai passage dans le vide. Les fusions de piles et les
     * déchargements de chunks retirent aussi des items, et les compteraient une seconde fois.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemVoid(EntityRemoveEvent e) {
        if (e.getCause() != EntityRemoveEvent.Cause.OUT_OF_WORLD || !(e.getEntity() instanceof Item item)) return;
        ItemStack stack = item.getItemStack();
        if (blacklist.contains(stack.getType())) return;
        Island island = islandAround(item.getLocation());
        // Le spawn compte comme une île, mais personne ne peut y ouvrir le Marchand
        if (island == null || island.isSpawn()) return;
        UUID id = island.getUniqueId();
        track(id, stack.asOne(), stackAmounts.of(item, stack.getAmount()));
    }

    /** Ajoute {@code quantity} exemplaires de {@code template} aux items tombés dans le vide de l'île. */
    private void track(UUID island, ItemStack template, int quantity) {
        Map<String, TrackedItem> map = islandsItems.computeIfAbsent(island, k -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis() / 1000L;
        // Les mondes tiquent en parallèle : la recherche puis le cumul (ou la création) se font sous le verrou de la map de l'île
        synchronized (map) {
            Map<ItemStack, String> keys = keysByTemplate.computeIfAbsent(island, k -> new ConcurrentHashMap<>());
            String known = keys.get(template);
            TrackedItem existing = known == null ? null : map.get(known);
            // Le cumul remplace l'entrée seulement si elle y est encore : un item racheté entre-temps n'est jamais remis
            if (existing == null || existing.expireAt() <= now
                || map.computeIfPresent(known, (key, current) -> current.plus(quantity)) == null) {
                String key = UUID.randomUUID().toString();
                map.put(key, new TrackedItem(key, template, quantity, now + defaultExpireSeconds, null));
                keys.put(template, key);
            }
        }
        dirty.set(true);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Menu
    // ---------------------------------------------------------------------------------------------------------------

    private void openOwnMenu(Player player) {
        Island island = SuperiorSkyblockAPI.getPlayer(player).getIsland();
        if (island == null) {
            send(player, "no-island");
            return;
        }
        openMenu(player, island.getUniqueId(), 1);
    }

    /** /void &lt;joueur&gt; (et /shvoiditems view) : le menu de l'île d'un autre joueur, réservé aux admins. */
    private void openMenuOf(Player viewer, String targetName) {
        if (!viewer.hasPermission(ADMIN_SUBCOMMANDS.get("view"))) {
            send(viewer, "no-permission");
            return;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            send(viewer, "player-not-found");
            return;
        }
        Island island = SuperiorSkyblockAPI.getPlayer(target).getIsland();
        if (island == null) {
            send(viewer, "target-no-island");
            return;
        }
        openMenu(viewer, island.getUniqueId(), 1);
    }

    /** Ouvre le menu de l'île à la page demandée (ramenée entre la première et la dernière). */
    private void openMenu(Player viewer, UUID island, int requestedPage) {
        List<TrackedItem> entries = entriesOf(island);
        int pages = pageCount(entries.size());
        int page = Math.min(Math.max(1, requestedPage), pages);
        VoidMenu menu = new VoidMenu(island, page, pages, LEGACY.deserialize(
            menuTitle.replace("%page%", String.valueOf(page)).replace("%max%", String.valueOf(pages))));
        placeButtons(menu);
        fill(menu, entries);
        viewer.openInventory(menu.getInventory());
    }

    private int pageCount(int entries) {
        return Math.max(1, (entries + itemsPerPage - 1) / itemsPerPage);
    }

    /** Items de l'île, les plus proches de l'expiration d'abord. */
    private List<TrackedItem> entriesOf(UUID island) {
        Map<String, TrackedItem> map = islandsItems.get(island);
        if (map == null) return List.of();
        return map.values().stream()
            .filter(item -> !item.template().getType().isAir())
            .sorted(Comparator.comparingLong(TrackedItem::expireAt).thenComparing(TrackedItem::id))
            .toList();
    }

    /** Boutons de navigation et de retour : fixes pour la vie du menu, puisque sa page et son nombre de pages le sont. */
    private void placeButtons(VoidMenu menu) {
        Inventory inv = menu.getInventory();
        MenuItemDef prev = menuItems.get("prev-page");
        MenuItemDef next = menuItems.get("next-page");
        MenuItemDef close = menuItems.get("close");
        if (prev != null && menu.page() > 1) inv.setItem(prev.slot(), prev.icon());
        if (next != null && menu.page() < menu.pages()) inv.setItem(next.slot(), next.icon());
        if (close != null) inv.setItem(close.slot(), close.icon());
        MenuItemDef bought = purchasesButton();
        if (bought != null) inv.setItem(bought.slot(), bought.icon());
    }

    /** Bouton « Derniers rachats » du menu, null s'il est retiré ou si un autre bouton a déjà son emplacement. */
    private MenuItemDef purchasesButton() {
        MenuItemDef button = history.buttons().get("button");
        if (button == null || menuItems.values().stream().anyMatch(other -> other.slot() == button.slot())) return null;
        return button;
    }

    /** Écrit les items de la page dans leurs emplacements, et vide ceux qui ne servent plus. */
    private void fill(VoidMenu menu, List<TrackedItem> entries) {
        Inventory inv = menu.getInventory();
        long now = System.currentTimeMillis() / 1000L;
        int first = (menu.page() - 1) * itemsPerPage;
        for (int slot = 0; slot < itemsPerPage; slot++) {
            int index = first + slot;
            inv.setItem(slot, index < entries.size() ? icon(entries.get(index), now) : null);
        }
    }

    private ItemStack icon(TrackedItem entry, long now) {
        try {
            ItemStack stack = entry.template().clone();
            stack.setAmount(Math.min(entry.amount(), stack.getMaxStackSize()));
            ItemMeta meta = stack.getItemMeta();
            List<Component> lore = new ArrayList<>();
            for (String line : loreTemplate) {
                if (ORIGINAL_LORE.equals(line)) {
                    List<Component> original = meta.lore();
                    if (original != null) lore.addAll(original);
                } else {
                    lore.add(itemText(line
                        .replace("%quantity%", String.valueOf(entry.amount()))
                        .replace("%countdown%", countdown(entry.expireAt() - now))
                        .replace("%price%", String.valueOf((int) Math.ceil(priceOf(entry))))));
                }
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(itemIdKey, PersistentDataType.STRING, entry.id());
            stack.setItemMeta(meta);
            return stack;
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "Erreur lors du traitement de l'item " + entry.id()
                + " (template=" + entry.template() + ", amount=" + entry.amount() + ")", ex);
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Derniers rachats
    // ---------------------------------------------------------------------------------------------------------------

    /** Ouvre les derniers rachats de l'île à la page demandée (ramenée entre la première et la dernière). */
    private void openPurchases(Player viewer, UUID island, int requestedPage) {
        History settings = history;
        List<Purchases.Purchase> list = purchases.of(island);
        int pages = pageCount(list.size());
        int page = Math.min(Math.max(1, requestedPage), pages);
        PurchasesMenu menu = new PurchasesMenu(island, page, pages, LEGACY.deserialize(
            settings.title().replace("%page%", String.valueOf(page)).replace("%max%", String.valueOf(pages))));
        Inventory inv = menu.getInventory();
        int first = (page - 1) * itemsPerPage;
        for (int slot = 0; slot < itemsPerPage && first + slot < list.size(); slot++) {
            inv.setItem(slot, purchaseIcon(list.get(first + slot), settings));
        }
        MenuItemDef empty = settings.buttons().get("empty");
        if (list.isEmpty() && empty != null) inv.setItem(empty.slot(), empty.icon());
        MenuItemDef prev = menuItems.get("prev-page");
        MenuItemDef next = menuItems.get("next-page");
        MenuItemDef back = settings.buttons().get("back");
        if (prev != null && page > 1) inv.setItem(prev.slot(), prev.icon());
        if (next != null && page < pages) inv.setItem(next.slot(), next.icon());
        if (back != null) inv.setItem(back.slot(), back.icon());
        viewer.openInventory(inv);
    }

    /** L'item racheté, avec qui l'a repris, quand et pour combien. */
    private ItemStack purchaseIcon(Purchases.Purchase purchase, History settings) {
        ItemStack stack = purchase.item().clone();
        stack.setAmount(Math.min(purchase.amount(), Math.max(1, stack.getMaxStackSize())));
        String price = ("money".equals(purchase.currency()) ? settings.priceMoney() : purchase.price() == 1 ? settings.priceOne() : settings.priceMany())
            .replace("%amount%", String.valueOf(purchase.price()));
        String date = settings.date().format(Instant.ofEpochSecond(purchase.when()).atZone(ZoneId.systemDefault()));
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = new ArrayList<>();
        for (String line : settings.lore()) {
            if (ORIGINAL_LORE.equals(line)) {
                List<Component> original = meta.lore();
                if (original != null) lore.addAll(original);
            } else {
                lore.add(itemText(line.replace("%player%", purchase.player()).replace("%quantity%", String.valueOf(purchase.amount()))
                    .replace("%price%", price).replace("%date%", date)));
            }
        }
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void clickPurchases(Player p, PurchasesMenu menu, int slot) {
        MenuItemDef back = history.buttons().get("back");
        MenuItemDef prev = menuItems.get("prev-page");
        MenuItemDef next = menuItems.get("next-page");
        if (back != null && slot == back.slot()) {
            play(navTone, p);
            openMenu(p, menu.island(), 1);
        } else if (prev != null && slot == prev.slot() && menu.page() > 1) {
            play(navTone, p);
            openPurchases(p, menu.island(), menu.page() - 1);
        } else if (next != null && slot == next.slot() && menu.page() < menu.pages()) {
            play(navTone, p);
            openPurchases(p, menu.island(), menu.page() + 1);
        }
    }

    private PurchasesMenu purchasesMenuOf(Player viewer) {
        return viewer.getOpenInventory().getTopInventory().getHolder(false) instanceof PurchasesMenu menu ? menu : null;
    }

    /** Menu ouvert par ce joueur, ou null s'il regarde autre chose. */
    private VoidMenu menuOf(Player viewer) {
        // false : pas de copie de l'état du bloc quand le joueur a un coffre ouvert
        return viewer.getOpenInventory().getTopInventory().getHolder(false) instanceof VoidMenu menu ? menu : null;
    }

    /** Une seule tâche pour tous les menus ouverts : compte à rebours et quantités à jour, sans état par joueur. */
    private void refreshMenus() {
        for (Player viewer : getServer().getOnlinePlayers()) {
            VoidMenu menu = menuOf(viewer);
            if (menu == null) continue;
            List<TrackedItem> entries = entriesOf(menu.island());
            // Le nombre de pages a changé : le titre est périmé, et la page n'existe peut-être plus
            if (pageCount(entries.size()) != menu.pages()) openMenu(viewer, menu.island(), menu.page());
            else fill(menu, entries);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof PurchasesMenu bought) {
            // Lecture seule : les items montrés sont des copies, aucun clic n'en sort une
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p && e.getClickedInventory() == e.getView().getTopInventory()) clickPurchases(p, bought, e.getSlot());
            return;
        }
        if (!(e.getView().getTopInventory().getHolder(false) instanceof VoidMenu menu)) return;
        e.setCancelled(true);
        // Un clic dans l'inventaire du joueur ne doit rien acheter
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.isEmpty()) return;

        int slot = e.getSlot();
        MenuItemDef close = menuItems.get("close");
        if (close != null && slot == close.slot()) {
            if (close.command() != null && !close.command().isEmpty()) {
                play(navTone, p);
                p.performCommand(close.command());
            } else p.closeInventory();
            return;
        }
        MenuItemDef prev = menuItems.get("prev-page");
        MenuItemDef next = menuItems.get("next-page");
        if (prev != null && slot == prev.slot()) {
            play(navTone, p);
            openMenu(p, menu.island(), menu.page() - 1);
            return;
        }
        if (next != null && slot == next.slot()) {
            play(navTone, p);
            openMenu(p, menu.island(), menu.page() + 1);
            return;
        }
        MenuItemDef bought = purchasesButton();
        if (bought != null && slot == bought.slot()) {
            if (stillMember(p, menu.island())) {
                play(navTone, p);
                openPurchases(p, menu.island(), 1);
            }
            return;
        }

        // Identification exacte par l'id posé en PDC : deux items du même type ne se confondent pas
        String itemId = clicked.getItemMeta().getPersistentDataContainer().get(itemIdKey, PersistentDataType.STRING);
        if (itemId != null) buy(p, menu.island(), itemId);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        // Un item glissé dans le menu serait perdu à la fermeture
        Object holder = e.getView().getTopInventory().getHolder(false);
        if (holder instanceof VoidMenu || holder instanceof PurchasesMenu) e.setCancelled(true);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Rachat
    // ---------------------------------------------------------------------------------------------------------------

    /** Même contrôle qu'à l'ouverture : le menu peut rester ouvert après une exclusion de l'île. */
    private boolean mayBuy(Player p, UUID island) {
        if (p.hasPermission(ADMIN_SUBCOMMANDS.get("view"))) return true;
        Island own = SuperiorSkyblockAPI.getPlayer(p).getIsland();
        return own != null && own.getUniqueId().equals(island);
    }

    /** {@link #mayBuy}, et sinon le refus : message, son, menu fermé. */
    private boolean stillMember(Player p, UUID island) {
        if (mayBuy(p, island)) return true;
        send(p, "not-member");
        play(denyTone, p);
        p.closeInventory();
        return false;
    }

    private void buy(Player p, UUID island, String itemId) {
        if (!stillMember(p, island)) return;
        Map<String, TrackedItem> items = islandsItems.get(island);
        TrackedItem item = items == null ? null : items.get(itemId);
        if (item == null) return;
        // Seul ce qui tient chez le joueur est payé et donné, le reste du tas attend chez le Marchand
        Share share = Share.of(item.amount(), priceOf(item), giver.room(p, item.template(), item.amount()));
        if (share.taken() == 0) {
            send(p, "purchase-no-space");
            play(denyTone, p);
            return;
        }
        if (!hasSufficientFunds(p, share.price())) {
            send(p, "purchase-no-funds", "%currency%", currencyName());
            play(denyTone, p);
            return;
        }
        // Retrait de la map avant de payer et de donner : un second clic ne trouve plus l'item, et un cumul arrivé
        // depuis la lecture (l'entrée a changé) annule ce rachat plutôt que de donner autre chose que ce qui a été vu
        if (!items.remove(itemId, item)) return;
        if (!withdrawFunds(p, share.price())) {
            items.put(itemId, item);
            send(p, "purchase-no-funds", "%currency%", currencyName());
            play(denyTone, p);
            return;
        }
        // Le reste revient avant le don, sous un autre id : le clic d'un autre membre au même instant visait le tas entier et ne
        // prend rien, et une chute du même item ouvre un nouveau tas, à son prix à lui
        if (share.left() > 0) {
            String leftId = UUID.randomUUID().toString();
            items.put(leftId, new TrackedItem(leftId, item.template(), share.left(), item.expireAt(), share.leftPrice()));
        }
        dirty.set(true);
        giver.give(p, item.template(), share.taken());
        int paid = (int) Math.ceil(share.price());
        purchases.add(island, new Purchases.Purchase(System.currentTimeMillis() / 1000L, p.getName(), item.template(), share.taken(),
            paid, currencyType), history.max());
        ActionLog.write(this, purchaseLogFile, purchaseLogFormat
            .replace("%player%", p.getName())
            .replace("%amount%", String.valueOf(share.taken()))
            .replace("%item%", itemName(item.template()))
            .replace("%price%", String.valueOf(paid)));
        // Écrits tout de suite des deux côtés : une coupure nette du serveur ne rend pas l'item une seconde fois
        p.saveData();
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            saveData();
            purchases.save();
        });
        play(buyTone, p);
        if (share.left() == 0) send(p, "purchase-success");
        else send(p, "purchase-partial", "%amount%", number(share.taken()), "%left%", number(share.left()));
        p.closeInventory();
    }

    private boolean hasSufficientFunds(Player p, double price) {
        if ("money".equals(currencyType)) return economy.has(p, price);
        if ("item".equals(currencyType)) {
            int needed = (int) Math.ceil(price);
            return Arrays.stream(p.getInventory().getContents())
                .filter(Objects::nonNull)
                .filter(i -> i.getType() == currencyItem)
                .mapToInt(ItemStack::getAmount)
                .sum() >= needed;
        }
        return false;
    }

    /** Prend le prix ; faux si la banque a refusé (rien n'est alors pris). */
    private boolean withdrawFunds(Player p, double price) {
        if ("money".equals(currencyType)) {
            return price <= 0 || economy.withdrawPlayer(p, price).transactionSuccess();
        }
        if ("item".equals(currencyType)) {
            int needed = (int) Math.ceil(price);
            for (int i = 0; i < p.getInventory().getSize() && needed > 0; i++) {
                ItemStack item = p.getInventory().getItem(i);
                if (item != null && item.getType() == currencyItem) {
                    int amt = item.getAmount();
                    if (amt <= needed) {
                        p.getInventory().setItem(i, null);
                        needed -= amt;
                    } else {
                        item.setAmount(amt - needed);
                        needed = 0;
                    }
                }
            }
            p.updateInventory();
        }
        return true;
    }

    /** Prix d'un tas entier : celui de son matériau, ou ce qui reste à payer d'un tas déjà racheté en partie. */
    private double priceOf(TrackedItem item) {
        return item.price() != null ? item.price() : customPrices.getOrDefault(item.template().getType(), defaultPrice);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Textes
    // ---------------------------------------------------------------------------------------------------------------

    /** Texte du compte à rebours d'un item, en codes '&amp;' (le temps restant, ou « expiré »). */
    private String countdown(long secs) {
        if (secs <= 0) return message("expired");
        return countdownFormat
            .replace("%h%", String.valueOf(secs / 3600))
            .replace("%m%", String.valueOf((secs % 3600) / 60))
            .replace("%s%", String.valueOf(secs % 60));
    }

    private String message(String key) {
        return messages.getOrDefault(key, key);
    }

    /** Une quantité comme on l'écrit : 2 304. */
    private static String number(int quantity) {
        return String.format(Locale.ROOT, "%,d", quantity).replace(',', ' ');
    }

    /** Envoie le message {@code key} ; {@code replacements} alterne texte cherché et texte mis à sa place. */
    private void send(CommandSender to, String key, String... replacements) {
        String text = message(key);
        for (int i = 0; i + 1 < replacements.length; i += 2) text = text.replace(replacements[i], replacements[i + 1]);
        to.sendMessage(LEGACY.deserialize(text));
    }

    /** Texte d'un item (nom, lore) : pas d'italique, sauf là où le texte le demande avec '&amp;o'. */
    private static Component itemText(String legacy) {
        return LEGACY.deserialize(legacy).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Monnaie du menu, pour le placeholder %currency% de purchase-no-funds. */
    private String currencyName() {
        return "money".equals(currencyType) ? message("currency-money") : currencyItem == null ? "" : prettyName(currencyItem);
    }

    /** Nom personnalisé de l'objet, sinon son type écrit lisiblement (Diamond Sword). */
    private static String itemName(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return PlainTextComponentSerializer.plainText().serialize(Objects.requireNonNull(meta.displayName()));
        return prettyName(stack.getType());
    }

    private static String prettyName(Material material) {
        StringBuilder name = new StringBuilder();
        for (String word : material.getKey().getKey().split("_")) {
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }

    /** Un son de la config avec son volume et sa hauteur. */
    private record Tone(Sound sound, float volume, float pitch) {
    }

    private static void play(Tone tone, Player p) {
        if (tone != null) p.playSound(p.getLocation(), tone.sound(), tone.volume(), tone.pitch());
    }

    /**
     * Son d'une option (clé, puis clé-volume et clé-pitch) : vide ou none = aucun son, une clé absente prend la valeur
     * de la charte.
     */
    private Tone tone(FileConfiguration cfg, String path, String fallback, double volume, double pitch) {
        String raw = cfg.getString(path, fallback);
        if (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("none")) return null;
        Sound sound = sound(raw);
        if (sound == null) {
            getLogger().warning(path + " invalide : aucun son ne sera joué.");
            return null;
        }
        return new Tone(sound, (float) Math.clamp(cfg.getDouble(path + "-volume", volume), 0, 4),
            (float) Math.clamp(cfg.getDouble(path + "-pitch", pitch), 0.5, 2));
    }

    /** Son lu en config : ancien nom (ENTITY_PLAYER_LEVELUP) ou clé (minecraft:entity.player.levelup) ; null si inconnu. */
    private static Sound sound(String raw) {
        return NomsJeu.son(raw, null, null);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Données
    // ---------------------------------------------------------------------------------------------------------------

    /** Bouton du menu : son icône toute faite, son emplacement et, pour le retour, la commande lancée au clic. */
    private record MenuItemDef(ItemStack icon, int slot, String command) {
    }

    /**
     * Réglages de la page « Derniers rachats » : durée et nombre gardés, textes, et ses boutons (button dans le menu
     * principal, back et empty dans la page).
     */
    private record History(int keepDays, int max, String title, DateTimeFormatter date, String priceOne, String priceMany,
                           String priceMoney, List<String> lore, Map<String, MenuItemDef> buttons) {
    }

    /**
     * Item tombé dans le vide, regroupé par île. Immuable : un cumul remplace l'entrée par une copie de plus grande quantité,
     * ce qui laisse la sauvegarde asynchrone et les mondes tiqués en parallèle lire une entrée toujours cohérente.
     *
     * @param id       clé dans la map de l'île, posée en PDC sur l'icône du menu
     * @param template un exemplaire de l'item
     * @param amount   quantité totale
     * @param expireAt fin de validité, en secondes depuis l'epoch
     * @param price    ce qui reste à payer d'un tas racheté en partie, null pour un tas entier (prix de config.yml)
     */
    private record TrackedItem(String id, ItemStack template, int amount, long expireAt, Double price) {

        TrackedItem plus(int quantity) {
            return new TrackedItem(id, template, (int) Math.min(Integer.MAX_VALUE, (long) amount + quantity), expireAt, price);
        }
    }
}
