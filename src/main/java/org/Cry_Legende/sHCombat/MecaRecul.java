package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Recul à l'ancienne d'un joueur frappé : vitesse d'avant le coup freinée, poussée fixe à l'opposé de l'attaquant,
 * bonus de sprint et d'enchantement Recul dans la direction où regarde l'attaquant. Le recul calculé au coup remplace,
 * au même tick, celui que le jeu envoie au joueur. Les flèches reçoivent la même poussée de base (Frappe reste celle du
 * jeu). La résistance au recul (netherite) est retirée à chaque dégât, sauf si l'option la garde.
 */
final class MecaRecul implements Listener {

    private final SHCombat plugin;

    private record Recul(Vector vitesse, int tick) {
    }

    private final Map<UUID, Recul> enAttente = new ConcurrentHashMap<>();

    MecaRecul(SHCombat plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void vitesse(PlayerVelocityEvent event) {
        if (this.enAttente.isEmpty()) {
            return;
        }
        Recul r = this.enAttente.remove(event.getPlayer().getUniqueId());
        if (r == null || r.tick != Bukkit.getCurrentTick()) {
            return;
        }
        event.setVelocity(r.vitesse.clone());
    }

    @EventHandler
    public void resistance(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victime) || !victime.isOnline()) {
            return;
        }
        Mecaniques mec = this.plugin.mecaniques();
        Regles r;
        if (event.getCause() == DamageCause.ENTITY_ATTACK && event instanceof EntityDamageByEntityEvent coup) {
            r = mec.regles(coup.getDamager());
        } else {
            r = mec.regles(victime);
        }
        if (r == null || !r.recul || r.reculResistance) {
            return;
        }
        AttributeInstance a = victime.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (a == null) {
            return;
        }
        for (AttributeModifier m : new ArrayList<>(a.getModifiers())) {
            a.removeModifier(m);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void coup(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof LivingEntity attaquant) || !(event.getEntity() instanceof Player victime)
                || event.getCause() != DamageCause.ENTITY_ATTACK) {
            return;
        }
        Mecaniques mec = this.plugin.mecaniques();
        Regles r = attaquant instanceof HumanEntity ? mec.regles(attaquant) : mec.regles(victime);
        if (r == null || !r.recul) {
            return;
        }
        Location la = attaquant.getLocation();
        Location lv = victime.getLocation();
        double d0 = la.getX() - lv.getX();
        double d1;
        for (d1 = la.getZ() - lv.getZ(); d0 * d0 + d1 * d1 < 1.0E-4D; d1 = (Math.random() - Math.random()) * 0.01D) {
            d0 = (Math.random() - Math.random()) * 0.01D;
        }
        double longueur = Math.sqrt(d0 * d0 + d1 * d1);
        Vector v = victime.getVelocity();
        v.setX((v.getX() / r.reculFriction) - (d0 / longueur * r.reculHorizontal));
        v.setY((v.getY() / r.reculFriction) + r.reculVertical);
        v.setZ((v.getZ() / r.reculFriction) - (d1 / longueur * r.reculHorizontal));

        EntityEquipment equipement = attaquant.getEquipment();
        if (equipement != null) {
            ItemStack main = equipement.getItemInMainHand();
            ItemStack tenu = main.getType() == Material.AIR ? equipement.getItemInOffHand() : main;
            int bonus = tenu.getEnchantmentLevel(Enchantment.KNOCKBACK);
            if (attaquant instanceof Player p && p.isSprinting()) {
                bonus++;
            }
            if (v.getY() > r.reculVerticalMax) {
                v.setY(r.reculVerticalMax);
            }
            if (bonus > 0) {
                float lacet = attaquant.getLocation().getYaw();
                v.add(new Vector(-Math.sin(lacet * 3.1415927F / 180.0F) * (float) bonus * r.reculBonusHorizontal,
                        r.reculBonusVertical,
                        Math.cos(lacet * 3.1415927F / 180.0F) * (float) bonus * r.reculBonusHorizontal));
            }
        }
        if (r.reculResistance) {
            AttributeInstance a = victime.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (a != null) {
                double reste = 1 - a.getValue();
                v.multiply(new Vector(reste, 1, reste));
            }
        }
        this.enAttente.put(victime.getUniqueId(), new Recul(v, Bukkit.getCurrentTick()));
    }

    /** Flèche qui touche un joueur : la poussée de base du jeu devient celle d'un coup à l'ancienne. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void fleche(EntityKnockbackEvent event) {
        if (event.getCause() != EntityKnockbackEvent.Cause.DAMAGE || !(event.getEntity() instanceof Player victime)) {
            return;
        }
        if (!(victime.getLastDamageCause() instanceof EntityDamageByEntityEvent degat) || degat.isCancelled()
                || degat.getCause() != DamageCause.PROJECTILE || !(degat.getDamager() instanceof Projectile fleche)) {
            return;
        }
        EntityType type = fleche.getType();
        if (type != EntityType.ARROW && type != EntityType.SPECTRAL_ARROW) {
            return;
        }
        Entity source = event instanceof EntityPushedByEntityAttackEvent pousse ? pousse.getPushedBy() : null;
        if (!(fleche.getShooter() instanceof Entity tireur) || (source != null && source != fleche && source != tireur)) {
            return;
        }
        Regles r = this.plugin.mecaniques().regles(tireur, victime);
        if (r == null || !r.recul) {
            return;
        }
        Vector avant = victime.getVelocity();
        Vector direction = tireur.getLocation().toVector().subtract(victime.getLocation().toVector()).setY(0);
        if (direction.lengthSquared() < 1.0E-4) {
            return;
        }
        Vector voulu = avant.clone().multiply(1.0 / r.reculFriction).subtract(direction.normalize().multiply(r.reculHorizontal));
        voulu.setY(Math.min(r.reculVerticalMax, avant.getY() / r.reculFriction + r.reculVertical));
        if (r.reculResistance) {
            AttributeInstance a = victime.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (a != null) {
                double reste = Math.max(0, 1 - a.getValue());
                voulu.multiply(new Vector(reste, 1, reste));
            }
        }
        // le recul du jeu (ajouté à la vitesse d'avant) devient celui d'un coup à l'ancienne
        event.setKnockback(voulu.subtract(avant));
    }

    void oublier(UUID id) {
        this.enAttente.remove(id);
    }

    void menage() {
        int t = Bukkit.getCurrentTick();
        this.enAttente.values().removeIf(r -> r.tick != t);
    }

    void vider() {
        this.enAttente.clear();
    }
}
