package org.Cry_Legende.sHVoidItems;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.logging.Logger;

/**
 * Lecture de data.yml et de purchases.yml. Pris pour un fichier vide, un fichier abîmé serait réécrit vide à la première chute dans le
 * vide : toutes les îles perdraient leurs items.
 */
final class DataFile {

    private DataFile() {
    }

    /**
     * Le contenu du fichier. Abîmé, il est mis de côté et tout repart de zéro.
     *
     * @return null si le fichier n'a pas pu être lu ni mis de côté : il ne faut alors jamais l'écrire
     */
    static YamlConfiguration load(File file, Logger logger) {
        YamlConfiguration yaml = new YamlConfiguration();
        if (!file.isFile()) return yaml;
        try {
            yaml.load(file);
            return yaml;
        } catch (InvalidConfigurationException e) {
            File aside = new File(file.getPath() + ".illisible-" + System.currentTimeMillis());
            if (file.renameTo(aside)) {
                logger.severe(file.getName() + " est abîmé : il est gardé dans " + aside.getName()
                    + " (à corriger puis à remettre, serveur éteint) et tout repart de zéro. " + e.getMessage());
                return new YamlConfiguration();
            }
            logger.severe(file.getName() + " est abîmé et n'a pas pu être mis de côté : rien n'y sera écrit. " + e.getMessage());
        } catch (IOException e) {
            logger.severe(file.getName() + " illisible : rien n'y sera écrit jusqu'au prochain démarrage. " + e);
        }
        return null;
    }
}
