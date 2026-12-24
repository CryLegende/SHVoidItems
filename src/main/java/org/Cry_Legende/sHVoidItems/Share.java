package org.Cry_Legende.sHVoidItems;

/**
 * Part d'un tas rachetée en une fois. Le prix d'un tas vaut pour le tas entier, quelle que soit sa quantité : une part paie la
 * fraction qu'elle emporte, arrondie à l'unité au-dessus, et le reste garde ce qui n'a pas été payé. Repris en plusieurs fois, un tas
 * coûte donc ce qu'il aurait coûté d'un coup, et sa première part n'est jamais gratuite.
 *
 * @param taken     exemplaires donnés, 0 si rien ne tient
 * @param price     prix de ces exemplaires
 * @param left      exemplaires qui restent chez le Marchand
 * @param leftPrice prix de ce reste
 */
record Share(int taken, double price, int left, double leftPrice) {

    /** Ce qu'emporte un joueur qui a de la place pour {@code room} exemplaires d'un tas de {@code amount} au prix {@code price}. */
    static Share of(int amount, double price, int room) {
        int taken = Math.max(0, Math.min(room, amount));
        if (taken == amount) return new Share(amount, price, 0, 0);
        double due = Math.min(price, Math.ceil(price * taken / amount));
        return new Share(taken, due, amount - taken, price - due);
    }
}
