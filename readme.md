# NMinimapIrisBlocker
Translation-resolve-method mods detector. Designed to use with [NMinimap](https://github.com/NezuShin/NMinimap) but can also work separately.

![](images/iris_blocker_showcase.png)

### Features

- Configurable mod list (via `restricted-translations` config property)
- Configurable blocked commands for players with these mods installed.
- No restrictions for players with [Stitch](https://github.com/AshleyThew/stitch) mod, which makes minimap work with shaders (via `bypass-channels` config property)
- On-join check for players
- Automatic NMinimap disable for players with restrictions

### Supported server platforms
- [Papermc](https://papermc.io/software/paper/)
- [Folia](https://papermc.io/software/folia/)
- [Spigot](https://www.spigotmc.org/)

### Dependencies

- [Packet events](https://www.spigotmc.org/resources/packetevents-api.80279/) or [ProtocolLib](https://www.spigotmc.org/resources/protocollib.1997/)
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

Force probe player
```java
public void myProbe(Player player) {
    NMinimapIrisBlocker.getInstance().probe(player, ProbeCause.CUSTOM)
            .thenAccept(result -> {
                System.out.println("CHECK RESULT: " + result.result());
                System.out.println("RESOLVED TRANSLATIONS");
                System.out.println(result.resolved());
            });
}
```
Handle on-join check (to open menu for example)
```java
@EventHandler
public void handleJoinCheck(AsyncPlayerCheckDoneEvent e) {
    if (!e.getCause().equals(ProbeCause.JOIN))
        return;
    var player = e.getPlayer();
    System.out.println("CHECK RESULT: " + e.getResult().result());
    System.out.println("RESOLVED TRANSLATIONS");
    System.out.println(e.getResult().resolved());

    player.openInventory(yourInventory);//etc
}
```

###  Looking for affordable and powerful Server hosting?
![](https://dash.galeniusnodes.com/templates/lagom2/assets/img/logo/logo_big_inverse.1453033100.png)
Make sure to check out [GaleniusNodes](https://dash.galeniusnodes.com/index.php?ref=nmap)! Starting at 3€/month.\
[With my link you can get 20% off Your first month](https://dash.galeniusnodes.com/index.php?ref=nmap)

### Help and support

If you have questions, want ask for a feature or report a bug - feel free to [open issue](https://github.com/NezuShin/NMinimap/issues),\
Also you can ask a question in the [discord server](https://discord.gg/rZ7gfCTr3Y).
