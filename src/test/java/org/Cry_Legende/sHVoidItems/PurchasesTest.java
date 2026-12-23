package org.Cry_Legende.sHVoidItems;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchasesTest {

    private static final UUID ILE = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();

    private final Purchases achats = new Purchases(null, Logger.getAnonymousLogger());

    private static Purchases.Purchase achat(long quand, String joueur) {
        return new Purchases.Purchase(quand, joueur, null, 1, 1, "item");
    }

    private List<String> joueurs(UUID ile) {
        return achats.of(ile).stream().map(Purchases.Purchase::player).toList();
    }

    @Test
    void lePlusRecentEstEnPremier() {
        achats.add(ILE, achat(10, "Alice"), 200);
        achats.add(ILE, achat(20, "Bruno"), 200);
        achats.add(AUTRE, achat(30, "Chloe"), 200);
        assertEquals(List.of("Bruno", "Alice"), joueurs(ILE));
        assertEquals(List.of("Chloe"), joueurs(AUTRE));
        assertTrue(achats.of(UUID.randomUUID()).isEmpty());
    }

    @Test
    void auDelaDuMaximumLePlusAncienPart() {
        for (int i = 0; i < 5; i++) achats.add(ILE, achat(i, "J" + i), 3);
        assertEquals(List.of("J4", "J3", "J2"), joueurs(ILE));
    }

    @Test
    void laPurgeOublieLesAnciensEtGardeLesAutresIles() {
        achats.add(ILE, achat(10, "Alice"), 200);
        achats.add(ILE, achat(50, "Bruno"), 200);
        achats.add(AUTRE, achat(10, "Chloe"), 200);
        achats.purge(40, 200);
        assertEquals(List.of("Bruno"), joueurs(ILE));
        assertTrue(achats.of(AUTRE).isEmpty());
    }

    @Test
    void unMaximumBaisseSAppliqueALaPurge() {
        for (int i = 0; i < 5; i++) achats.add(ILE, achat(100 + i, "J" + i), 200);
        achats.purge(0, 2);
        assertEquals(List.of("J4", "J3"), joueurs(ILE));
    }
}
