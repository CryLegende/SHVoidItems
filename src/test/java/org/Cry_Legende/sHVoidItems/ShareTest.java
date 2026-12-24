package org.Cry_Legende.sHVoidItems;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rachat d'un tas plus grand que la place libre : payé selon ce qui est reçu, jamais plus que le prix du tas. */
class ShareTest {

    @Test
    void unTasQuiTientSePaieEnEntierCommeAvant() {
        assertEquals(new Share(12, 1, 0, 0), Share.of(12, 1, 2304));
        assertEquals(new Share(64, 4, 0, 0), Share.of(64, 4, 64));
    }

    @Test
    void sansPlaceRienNEstPrisNiPaye() {
        assertEquals(new Share(0, 0, 3000, 4), Share.of(3000, 4, 0));
    }

    @Test
    void unePartPaieSaFractionArrondieAuDessusEtLeResteGardeLaSuite() {
        assertEquals(new Share(2304, 8, 696, 2), Share.of(3000, 10, 2304));
        assertEquals(new Share(1, 2, 1, 2), Share.of(2, 4, 1));
        // un tas à 1 éclat : la première part le paie, jamais gratuite, le reste ne coûte plus rien
        assertEquals(new Share(64, 1, 2936, 0), Share.of(3000, 1, 64));
    }

    @Test
    void enPlusieursFoisUnTasCouteSonPrixEtRienNeSePerd() {
        Random random = new Random(7);
        for (int essai = 0; essai < 20_000; essai++) {
            int amount = 1 + random.nextInt(10_000);
            double price = random.nextInt(4) == 0 ? random.nextInt(40) / 4.0 : random.nextInt(2_000);
            int left = amount;
            double toPay = price, paid = 0;
            while (left > 0) {
                Share share = Share.of(left, toPay, 1 + random.nextInt(3_000));
                String detail = amount + " à " + price + " : " + share;
                assertTrue(share.taken() > 0 && share.taken() + share.left() == left, detail);
                // jamais moins que la fraction emportée, jamais plus que ce qui restait à payer
                assertTrue(share.price() <= toPay && share.price() >= toPay * share.taken() / left - 1e-9, detail);
                paid += share.price();
                left = share.left();
                toPay = share.leftPrice();
            }
            assertEquals(price, paid, 1e-9);
        }
    }
}
