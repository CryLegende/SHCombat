<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHCombat

*Mode combat de l'arène (délai de combat, interdits, sanctions de la déconnexion en combat) et mécaniques de combat par monde.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale"> <img src="https://img.shields.io/badge/SkyHand-Lobby-3aa655?style=for-the-badge" alt="SkyHand Lobby">

</div>

---

## Présentation

Dans les mondes de combat, un joueur qui frappe un autre joueur, ou qui est frappé par lui, passe en combat pour quelques secondes (15 par défaut) ; le délai repart à chaque coup. Le temps restant s'affiche dans la barre d'action, puis « Vous n'êtes plus en combat ». Le combat finit à la fin du délai, à la mort du joueur, à la mort de son dernier adversaire, ou quand il quitte les mondes de combat.

Le plugin donne aussi, monde par monde, les mécaniques de combat d'avant la 1.9 (`mecaniques.yml`) : voir plus bas.

Utilisé sur : **Opale · Lobby** (sur le lobby, seulement les mécaniques : aucun monde de combat).

## Mise en combat

- Comptent les coups directs, les projectiles lancés par un joueur (sauf ceux de `mise-en-combat.projectiles-ignores`, la perle de l'Ender par défaut) et l'hameçon d'une canne à pêche. Les animaux apprivoisés, la TNT et les coups contre soi-même peuvent compter aussi (`mise-en-combat`).
- Personne n'est mis en combat quand le serveur passe sous `tps-minimum`.
- `shcombat.bypass` : jamais mis en combat.

## Pendant le combat

- Toutes les commandes sont refusées, sauf celles de `combat.commandes-permises` (messages privés par exemple).
- Le vol est coupé à l'entrée en combat et refusé ensuite ; la chute qui suit ne fait pas de dégâts.
- Les effets de `combat.effets-interdits` (invisibilité par défaut) sont retirés à l'entrée en combat et refusés ensuite. Une potion qui les donne ne se boit pas : le joueur la garde.
- Les zones sans combat sont les régions WorldGuard dont le drapeau `pvp` est refusé. Un joueur en combat qui essaie d'y entrer, à pied, sur une monture ou dans un véhicule, est repoussé ; s'il s'y retrouve quand même, il est ramené au dernier endroit hors zone dans la seconde.
- Une téléportation vers une zone sans combat ou hors des mondes de combat est refusée, sauf pour les causes de `combat.teleportations.causes-permises`.
- Chaque commande refusée le dit ; seule la même commande retapée dans les `combat.rafale-commande-secondes` (3 s) reste sans réponse. Les autres refus (vol, effets, zones, téléportations) ont leur message au plus une fois toutes les `combat.rappel-secondes` par sorte.

## Déconnexion en combat

Le joueur qui se déconnecte en combat est tué en partant (il garde ou perd ses objets selon la règle `keepInventory` du monde) et gagne une faute. Ses adversaires en sont prévenus. La console lance alors les commandes de `deconnexion.commandes`, puis celles du palier qui correspond à son nombre de fautes (`deconnexion.paliers`) : un palier vaut à partir de son nombre de fautes et jusqu'au palier suivant, le dernier vaut pour toutes les fautes au-delà. Une expulsion ne compte pas, qu'elle vienne du staff ou du serveur (déplacement refusé, objets jetés trop vite, spam : cela arrive aussi à un joueur honnête), sauf avec `deconnexion.punir-expulsion` ou si seul un client modifié peut l'avoir provoquée (il se frappe lui-même, envoie un caractère interdit). Un arrêt du serveur ne compte jamais.

Les fautes sont gardées dans `fautes.yml`, chacune avec sa date ; elle s'oublie après `deconnexion.oubli-jours` (30 jours, 0 : jamais) et les paliers comptent les fautes restantes. `/shcombat reset <joueur>` les remet à zéro.

## Nouveaux joueurs

À sa première connexion, un joueur ne peut pas être frappé par un autre joueur pendant `nouveaux-joueurs.protection-secondes`. Sa protection tombe s'il frappe ou accroche un joueur.

## Mécaniques de combat

`mecaniques.yml` donne à chaque monde un jeu de règles (`mondes`, `'*'` pour les autres mondes, `aucun` pour le combat du jeu). Un jeu de règles peut reprendre un autre avec `base` et ne changer que ce qu'il écrit. Chaque mécanique s'allume à part :

| Section | Ce qu'elle fait |
|---|---|
| `vitesse-attaque` | Vitesse d'attaque posée sur le joueur (40 : plus de recharge), avec une vitesse propre à certains objets en main (trident, masse, lances). |
| `delai-entre-coups` | Ticks pendant lesquels une entité frappée ne reprend que l'écart avec un coup plus fort, pour les joueurs et les créatures. |
| `degats-outils` | Dégâts de base de chaque outil et du trident lancé ; tranchant à 1,25 par niveau. Un outil aux dégâts changés par un autre plugin garde les siens. |
| `coups-critiques` | Coup critique dès que le joueur tombe (en sprint compris), avec ce multiplicateur. |
| `potions` | Force et faiblesse d'avant sur les coups, durée de chaque potion bue ou jetée. |
| `regeneration` | Régénération par la nourriture : soin, intervalle, épuisement. |
| `armure`, `usure-armure` | Armure à 4 % par point, Résistance à 20 % par niveau, protections en points (tirage entre 50 et 100 %), usure d'un point à chaque coup selon Solidité. |
| `bouclier` | Blocage partiel : (dégâts − montant) × pourcentage, coups et projectiles. |
| `recul` | Recul d'un joueur frappé (coups et flèches), bonus de sprint et de Recul, résistance au recul retirée ou gardée. |
| `canne-a-peche`, `projectiles` | Lancer et gravité de l'hameçon ; boules de neige, œufs et perles qui touchent (pour le recul). |
| `pommes-dorees` | Délai, effets d'avant, recette de la pomme enchantée. |
| `main-secondaire`, `fabrication` | Objets refusés dans la main secondaire ; objets que les joueurs ne peuvent plus obtenir (établi, fabricateur, villageois), et repris à ceux qui en ont si `retirer` est à `true` (liste dans `objets-retires.txt`). |
| `alambic`, `perles`, `chorus` | Alambic rempli de poudre à l'ouverture ; perles sans délai du jeu (délai du serveur) ; faim, saturation et téléportation du fruit de chorus. |
| `balayage`, `sons-attaque`, `blocage-epee` | Balayage de l'épée coupé ; sons de coup coupés (avec packetevents) ; blocage à l'épée par un bouclier temporaire. |

La vitesse d'attaque et le délai entre deux coups sont remis aux valeurs du jeu au départ du joueur, à l'entrée dans un monde sans ces règles et à l'arrêt du serveur : le fichier d'un joueur garde toujours les valeurs du jeu. Les lignes « OCM Damage: … » d'une ancienne infobulle de dégâts sont retirées des outils (connexion, outil pris en main ou cliqué).

## Placeholders

| Placeholder | Donne |
|---|---|
| `%shcombat_en_combat%` | `oui` en combat, `non` sinon. |
| `%shcombat_temps%` | Secondes de combat restantes (`0` hors combat). |
| `%shcombat_adversaire%` | Pseudo du dernier adversaire (vide hors combat). |

Exemple d'étiquette au-dessus du joueur (ChangeOutput) : `%changeoutput_equals_input:{shcombat_en_combat}_matcher:oui_ifmatch:En combat_else:{player_name}%`.

## Performance

L'état des combats et des mécaniques est partagé sans verrou entre les fils qui reçoivent les coups (tables concurrentes, réglages immuables remplacés en bloc au rechargement). Un joueur hors combat ne coûte qu'une lecture de table par déplacement. Une seule tâche, une fois par seconde et hors du fil principal, parcourt les joueurs en combat : la barre d'action n'est envoyée que quand la seconde affichée change (et toutes les 2 secondes au plus tard), jamais à un joueur hors combat.

## Dépendances

- Optionnelles : `WorldGuard` (zones sans combat), `PlaceholderAPI` (placeholders), `packetevents` (sons de coup coupés)

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/shcombat info <joueur>` | — | Combat en cours (temps restant, adversaires), fautes et protection d'un joueur. | `shcombat.admin.info` |
| `/shcombat reset <joueur>` | — | Remet à zéro les fautes d'un joueur, connecté ou non. | `shcombat.admin.reset` |
| `/shcombat end <joueur>` | — | Sort un joueur du combat (par exemple avant de le téléporter). | `shcombat.admin.end` |
| `/shcombat reload` | — | Relit `config.yml`, `messages.yml` et `mecaniques.yml`. Un fichier invalide ne change rien : le message donne le fichier et l'erreur. Les combats en cours et `fautes.yml` ne sont pas touchés. | `shcombat.admin.reload` |

`/shcombat` marche aussi depuis la console. Sans argument, il rappelle les sous-commandes que l'on a le droit d'utiliser.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shcombat.admin` | Toute l'administration (parent des quatre permissions suivantes). | `op` |
| `shcombat.admin.info` | `/shcombat info`. | `op` |
| `shcombat.admin.reset` | `/shcombat reset`. | `op` |
| `shcombat.admin.end` | `/shcombat end`. | `op` |
| `shcombat.admin.reload` | `/shcombat reload`. | `op` |
| `shcombat.bypass` | Jamais mis en combat. | `op` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHCombat/
├── <a href="src/main/resources/config.yml">config.yml</a>       mondes, durée, mise en combat, interdits, déconnexion et paliers, nouveaux joueurs
├── <a href="src/main/resources/mecaniques.yml">mecaniques.yml</a>   mécaniques de combat : jeu de règles de chaque monde et leurs réglages
├── <a href="src/main/resources/messages.yml">messages.yml</a>     textes du chat, de la barre d'action, de /shcombat et des mécaniques
└── fautes.yml       fautes de chaque joueur (écrit par le plugin)
</pre>

Les options nouvelles d'une version s'ajoutent seules aux fichiers du serveur.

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
