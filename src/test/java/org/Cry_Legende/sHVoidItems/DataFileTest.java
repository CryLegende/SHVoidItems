package org.Cry_Legende.sHVoidItems;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un fichier abîmé n'est jamais pris pour un fichier vide, donc jamais réécrit. */
class DataFileTest {

    private static final String SAIN = """
        ile-1:
          a:
            amount: 12
            expireAt: 99
        """;

    @TempDir
    Path dossier;

    private YamlConfiguration lire(String texte) throws Exception {
        Path fichier = dossier.resolve("data.yml");
        Files.writeString(fichier, texte);
        Logger muet = Logger.getAnonymousLogger();
        muet.setUseParentHandlers(false);
        return DataFile.load(fichier.toFile(), muet);
    }

    private List<String> fichiers() {
        return List.of(dossier.toFile().list());
    }

    @Test
    void unFichierSainEstLuSurPlace() throws Exception {
        assertEquals(12, lire(SAIN).getInt("ile-1.a.amount"));
        assertEquals(List.of("data.yml"), fichiers());
    }

    @Test
    void unFichierAbimeEstGardeEntierACote() throws Exception {
        String abime = SAIN + "ile-2:\n  b: \"coupé en plein milieu";
        assertTrue(lire(abime).getKeys(true).isEmpty());
        assertEquals(1, fichiers().size());
        String nom = fichiers().getFirst();
        assertTrue(nom.startsWith("data.yml.illisible-"), nom);
        assertEquals(abime, Files.readString(dossier.resolve(nom)));
    }

    @Test
    void laConsoleDonneLaLigneEnFrancais() throws Exception {
        StringBuilder dit = new StringBuilder();
        Logger journal = Logger.getAnonymousLogger();
        journal.setUseParentHandlers(false);
        journal.setFilter(ligne -> {
            dit.append(ligne.getMessage());
            return false;
        });
        Path fichier = dossier.resolve("data.yml");
        Files.writeString(fichier, SAIN + "ile-2:\n  b: \"coupé en plein milieu");
        DataFile.load(fichier.toFile(), journal);
        assertTrue(dit.toString().contains(", ligne ") && dit.toString().contains("guillemet"), dit.toString());
    }

    @Test
    void sansFichierRienALire() {
        assertTrue(DataFile.load(new File(dossier.toFile(), "absent.yml"), Logger.getAnonymousLogger()).getKeys(true).isEmpty());
    }
}
