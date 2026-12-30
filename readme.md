# NMinimapIrisBlocker
Translation-resolve-method mods detector. Designed to use with [NMinimap](https://github.com/NezuShin/NMinimap) but can also work separately.

![](images/iris_blocker_showcase.png)

### Features

- Configurable mod and client restriction rules (via `restrictions` section using translations, plugin channels, and client brands with `*` wildcards, plus per-rule `enabled` toggles)
- Per-rule neutralization (via `neutralized-by` using plugin channels, translations, or client brands — e.g., [Stitch](https://github.com/AshleyThew/stitch) mod neutralizing Iris shaders)
- Independent `blocked-commands` and custom denial `message` per rule (with fallback to global defaults)
- Versioned automatic config migrations (`config-version`, with automatic `.bak` backup) and safe auto-updates for bundled and custom language files (`auto-update-config`)
- On-join check for players
- Automatic NMinimap disable for players with restrictions

### Supported server platforms
- [Papermc](https://papermc.io/software/paper/)
- [Folia](https://papermc.io/software/folia/)
- [Spigot](https://www.spigotmc.org/)

### Dependencies

- [PacketEvents](https://www.spigotmc.org/resources/packetevents-api.80279/)
- [NMinimap](https://github.com/NezuShin/NMinimap) (Optional)

### Permissions

- `nminimap.skip-check` - access to bypass sign check
- `nminimap.admin` - access to admin features

### Admin commands

`/mib reload` - Reload plugin\
`/mib probe <player>` - Force probe player. Restrictions will not apply if player has `nminimap.skip-check` permission\
`/mib players` - Show list of players with restrictions 

### How does it work?

Minecraft client can resolve translations components (e.g. `iris.shaders.reloaded`, `item.minecraft.diamond`, etc.). 
Plugin utilizes it - opens and closes sign menu when player joining.

### API

Force probe player:
```java
public void myProbe(Player player) {
    NMinimapIrisBlocker.getInstance().probe(player, ProbeCause.CUSTOM)
            .thenAccept(result -> {
                System.out.println("CHECK RESULT: " + result.result());
                System.out.println("CLIENT BRAND: " + result.clientBrand());
                System.out.println("RESOLVED TRANSLATIONS: " + result.resolved());
                System.out.println("ACTIVE RESTRICTIONS: " + result.activeRestrictions());
                System.out.println("NEUTRALIZED RESTRICTIONS: " + result.neutralizedRestrictions());
            });
}
```
Query player restriction state:
```java
var api = NMinimapIrisBlocker.getInstance();
boolean restricted = api.isRestricted(player);
boolean blockedByIris = api.isRestrictedBy(player, "iris");
String clientBrand = api.getClientBrand(player);
List<RestrictionRule> activeRules = api.getActiveRestrictions(player);
```
Handle on-join check:
```java
@EventHandler
public void handleJoinCheck(AsyncPlayerCheckDoneEvent e) {
    if (!e.getCause().equals(ProbeCause.JOIN))
        return;
    var player = e.getPlayer();
    var data = e.getResult();
    System.out.println("CHECK RESULT: " + data.result());
    System.out.println("ACTIVE RESTRICTIONS: " + data.activeRestrictions());
    System.out.println("NEUTRALIZED RESTRICTIONS: " + data.neutralizedRestrictions());
}
```
React to restriction state changes (including late channel registration, brand updates, and reloads):
```java
@EventHandler
public void handleRestrictionsChange(PlayerRestrictionsChangeEvent e) {
    System.out.println(e.getPlayer().getName() + " changed (" + e.getCause() + "), restricted=" + e.isRestricted());
}
```

###  Looking for affordable and powerful Server hosting?
![](https://dash.galeniusnodes.com/templates/lagom2/assets/img/logo/logo_big_inverse.1453033100.png)
Make sure to check out [GaleniusNodes](https://dash.galeniusnodes.com/index.php?ref=nmap)! Starting at 3€/month.\
[With my link you can get 20% off Your first month](https://dash.galeniusnodes.com/index.php?ref=nmap)

### Help and support

If you have questions, want ask for a feature or report a bug - feel free to [open issue](https://github.com/NezuShin/NMinimap/issues),\
Also you can ask a question in the [discord server](https://discord.gg/rZ7gfCTr3Y).
