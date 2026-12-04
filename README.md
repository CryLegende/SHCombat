<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHCombat

*Mode combat de l'arène : délai de combat, interdits pendant le combat et sanctions de la déconnexion en combat.*

<img src="https://img.shields.io/badge/Paper-26.3-f2a900?style=for-the-badge" alt="Paper 26.3"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Dans les mondes de combat, un joueur qui frappe un autre joueur, ou qui est frappé par lui, passe en combat pour quelques secondes (15 par défaut) ; le délai repart à chaque coup. Le temps restant s'affiche dans la barre d'action, puis « Vous n'êtes plus en combat ». Le combat finit à la fin du délai, à la mort du joueur, à la mort de son dernier adversaire, ou quand il quitte les mondes de combat.

Utilisé sur : **Opale**.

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
- Chaque refus a son message, au plus une fois toutes les `combat.rappel-secondes` par sorte de refus.

## Déconnexion en combat

Le joueur qui se déconnecte en combat est tué en partant (il garde ou perd ses objets selon la règle `keepInventory` du monde) et gagne une faute. Ses adversaires en sont prévenus. La console lance alors les commandes de `deconnexion.commandes`, puis celles du palier qui correspond à son nombre de fautes (`deconnexion.paliers`) : un palier vaut à partir de son nombre de fautes et jusqu'au palier suivant, le dernier vaut pour toutes les fautes au-delà. Une expulsion ne compte pas (sauf avec `deconnexion.punir-expulsion`), un arrêt du serveur jamais.

Les fautes sont gardées dans `fautes.yml` ; `/shcombat reset <joueur>` les remet à zéro.

## Nouveaux joueurs

À sa première connexion, un joueur ne peut pas être frappé par un autre joueur pendant `nouveaux-joueurs.protection-secondes`. Sa protection tombe s'il frappe ou accroche un joueur.

## Placeholders

| Placeholder | Donne |
|---|---|
| `%shcombat_en_combat%` | `oui` en combat, `non` sinon. |
| `%shcombat_temps%` | Secondes de combat restantes (`0` hors combat). |

Exemple d'étiquette au-dessus du joueur (ChangeOutput) : `%changeoutput_equals_input:{shcombat_en_combat}_matcher:oui_ifmatch:En combat_else:{player_name}%`.

## Performance

L'état des combats est partagé sans verrou entre les fils qui reçoivent les coups. Un joueur hors combat ne coûte qu'une lecture de table par déplacement. Une seule tâche, une fois par seconde et hors du fil principal, parcourt les joueurs en combat : la barre d'action n'est envoyée que quand la seconde affichée change (et toutes les 2 secondes au plus tard), jamais à un joueur hors combat.

## Dépendances

- Optionnelles : `WorldGuard` (zones sans combat), `PlaceholderAPI` (placeholders)

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/shcombat info <joueur>` | — | Combat en cours (temps restant, adversaires), fautes et protection d'un joueur. | `shcombat.admin.info` |
| `/shcombat reset <joueur>` | — | Remet à zéro les fautes d'un joueur, connecté ou non. | `shcombat.admin.reset` |
| `/shcombat end <joueur>` | — | Sort un joueur du combat (par exemple avant de le téléporter). | `shcombat.admin.end` |
| `/shcombat reload` | — | Relit `config.yml` et `messages.yml`. Un fichier invalide ne change rien : le message donne le fichier et l'erreur. Les combats en cours et `fautes.yml` ne sont pas touchés. | `shcombat.admin.reload` |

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
├── <a href="src/main/resources/config.yml">config.yml</a>     mondes, durée, mise en combat, interdits, déconnexion et paliers, nouveaux joueurs
├── <a href="src/main/resources/messages.yml">messages.yml</a>   textes du chat, de la barre d'action et de /shcombat
└── fautes.yml     fautes de chaque joueur (écrit par le plugin)
</pre>

Les options nouvelles d'une version s'ajoutent seules aux fichiers du serveur.

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
