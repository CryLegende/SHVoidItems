<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHVoidItems

*Garde les items tombés dans le vide d'une île, rachetables auprès du Marchand des abîmes.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Garde les items tombés dans le vide d'une île, rachetables auprès du Marchand des abîmes.

Un item qui sort du monde par le bas, à moins de `void-margin` blocs d'une île, est retenu pour cette île : les items identiques se
cumulent et l'ensemble disparaît `defaults.expire-seconds` après le premier. Les membres de l'île les rachètent dans un menu de 54
emplacements (`/void`) contre des éclats d'écho, ou de l'argent Vault selon `currency.type`. Le prix se règle par matériau
(`custom.<MATÉRIAU>.price`) et `blacklist` écarte des matériaux. Être membre de l'île est vérifié à l'ouverture et à chaque rachat :
un joueur exclu pendant que son menu est ouvert ne rachète plus rien.

Un tas plus grand que la place libre du joueur se reprend en plusieurs fois : il reçoit ce qui tient, paie cette part du prix du tas
(arrondie à l'unité au-dessus) et lit combien il reste. Le reste garde sa date d'expiration et ne coûte plus que ce qui n'a pas été payé :
en plusieurs fois, un tas coûte ce qu'il aurait coûté d'un coup.

Le bouton « Derniers rachats » du menu ouvre une page en lecture seule, vue par tous les membres de l'île : chaque item repris, par qui,
pour combien et quand, du plus récent au plus ancien. Les rachats sont gardés dans `purchases.yml` pendant `history.keep-days` jours,
`history.max-per-island` au plus par île.

Chaque rachat est aussi écrit dans le fichier `rachats` de SHLogs (`plugins/SHLogs/SHVoidItems/`).

Utilisé sur : **Opale**.

## Dépendances

- Obligatoires : `SuperiorSkyblock2`, `Vault`
- Optionnelles : `SHLogs` (journal des rachats, sinon écrits dans la console), `WildStacker` (la quantité retenue pour une pile d'items au sol est sa quantité réelle, et non celle, plafonnée, de l'entité) et `SHInventoryPages` (un rachat se range dans l'inventaire porté puis dans les autres pages du joueur, sans demander d'emplacements libres dans l'inventaire porté)

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/void` | `/shvoid` | Ouvre le menu des Void Items de votre île, avec ses derniers rachats | `shvoiditems.use` |
| `/shvoiditems view <joueur>` | `/void <joueur>` | Ouvre le menu des Void Items de l'île d'un joueur en ligne (complétion des noms) | `shvoiditems.admin.view` |
| `/shvoiditems reload` | — | Relit `config.yml` et `messages.yml` (un fichier illisible ne change rien, `data.yml` et `purchases.yml` ne sont jamais relus) | `shvoiditems.admin.reload` |

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shvoiditems.use` | Permet d’ouvrir son propre menu void. | `true` |
| `shvoiditems.admin` | Toutes les sous-commandes de `/shvoiditems`. | `op` |
| `shvoiditems.admin.view` | Permet d’ouvrir le menu void d’un autre joueur. | `op` |
| `shvoiditems.admin.reload` | Recharger la configuration. | `op` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHVoidItems/
├── <a href="src/main/resources/config.yml">config.yml</a>
└── <a href="src/main/resources/messages.yml">messages.yml</a>
</pre>

`data.yml` (items en attente) et `purchases.yml` (rachats) sont écrits par le plugin, chaque minute s'ils ont changé et à chaque rachat. Si l'un
des deux est abîmé au démarrage, il est gardé sous le nom `<fichier>.illisible-<heure>` et la console le dit : une fois corrigé, il se remet à
sa place serveur éteint.

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
