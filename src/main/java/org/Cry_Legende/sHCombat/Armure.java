package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageType;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Armure à l'ancienne : 4 % de dégâts en moins par point d'armure (sans la solidité), 20 % par niveau de Résistance,
 * enchantements de protection en points (plafond 25, tirage entre 50 et 100 % si « hasard », puis plafond 20), et
 * absorption. Les étiquettes des types de dégâts du jeu (ignore l'armure, feu, explosion…) décident, avec la cause en
 * secours.
 */
@SuppressWarnings("deprecation")
final class Armure {

    private static final double PAR_POINT = 0.04;
    private static final double PAR_RESISTANCE = 0.2;
    private static final EquipmentSlot[] EMPLACEMENTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private static final Set<DamageCause> IGNORENT_ARMURE = EnumSet.of(DamageCause.FIRE_TICK, DamageCause.SUFFOCATION,
            DamageCause.DROWNING, DamageCause.STARVATION, DamageCause.FALL, DamageCause.VOID, DamageCause.CUSTOM,
            DamageCause.MAGIC, DamageCause.WITHER, DamageCause.FLY_INTO_WALL, DamageCause.DRAGON_BREATH,
            DamageCause.CRAMMING, DamageCause.FREEZE);

    /** Étiquettes des types de dégâts lues une fois (les objets Tag suivent les rechargements de packs). */
    private static final Map<String, Tag<DamageType>> ETIQUETTES = etiquettes();

    private Armure() {
    }

    private static Map<String, Tag<DamageType>> etiquettes() {
        Map<String, Tag<DamageType>> m = new java.util.HashMap<>();
        for (String nom : new String[]{"bypasses_armor", "bypasses_resistance", "bypasses_effects", "bypasses_enchantments",
                "is_fire", "is_explosion", "is_projectile", "is_fall", "bypasses_cooldown"}) {
            for (String registre : new String[]{"damage_type", "damage_types"}) {
                try {
                    Tag<DamageType> t = Bukkit.getTag(registre, NamespacedKey.minecraft(nom), DamageType.class);
                    if (t != null) {
                        m.put(nom, t);
                        break;
                    }
                } catch (RuntimeException e) {
                    // registre ou étiquette absents : la cause décide
                }
            }
        }
        return Map.copyOf(m);
    }

    /** Type de dégâts de l'évènement (null si le serveur ne le donne pas, ou s'il vaut « generic » sans être CUSTOM). */
    static DamageType type(EntityDamageEvent e) {
        try {
            DamageType t = e.getDamageSource().getDamageType();
            if (t == DamageType.GENERIC && e.getCause() != DamageCause.CUSTOM) {
                return null;
            }
            return t;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** L'étiquette vaut-elle pour ce type ; sans type ou sans étiquette, {@code secours}. */
    static boolean etiquette(DamageType type, String nom, boolean secours) {
        if (type == null) {
            return secours;
        }
        Tag<DamageType> t = ETIQUETTES.get(nom);
        return t == null ? secours : t.isTagged(type);
    }

    /** Pareil, mais null quand on ne sait pas. */
    private static Boolean etiquette(DamageType type, String nom) {
        if (type == null) {
            return null;
        }
        Tag<DamageType> t = ETIQUETTES.get(nom);
        return t == null ? null : t.isTagged(type);
    }

    /** Recalcule armure, résistance, enchantements et absorption dans {@code mods} (valeurs des modificateurs). */
    static void calculer(LivingEntity cible, Map<DamageModifier, Double> mods, EntityDamageEvent e, boolean hasard) {
        DamageCause cause = e.getCause();
        DamageType type = type(e);
        double points = points(cible);
        double facteur = Math.min(1.0, points * PAR_POINT);

        double courant = mods.get(DamageModifier.BASE) + mods.getOrDefault(DamageModifier.HARD_HAT, 0.0)
                + mods.getOrDefault(DamageModifier.BLOCKING, 0.0);

        if (mods.containsKey(DamageModifier.ARMOR)) {
            double reduction = 0;
            boolean ancienPasse = IGNORENT_ARMURE.contains(cause)
                    || (cause == DamageCause.CONTACT && cible.getLocation().getBlock().getType() == Material.POINTED_DRIPSTONE);
            boolean feuDirect = cause == DamageCause.FIRE && (type == null || type == DamageType.IN_FIRE);
            if (feuDirect || !etiquette(type, "bypasses_armor", ancienPasse)) {
                reduction = courant * -facteur;
            }
            mods.put(DamageModifier.ARMOR, reduction);
            courant += reduction;
        }

        boolean sansEffets = etiquette(type, "bypasses_effects", cause == DamageCause.STARVATION);
        if (mods.containsKey(DamageModifier.RESISTANCE)) {
            double reduction = 0;
            if (!sansEffets && !etiquette(type, "bypasses_resistance", cause == DamageCause.VOID)) {
                PotionEffect resistance = cible.getPotionEffect(PotionEffectType.RESISTANCE);
                if (resistance != null) {
                    int niveau = resistance.getAmplifier() + 1;
                    reduction = -Math.min(1.0, niveau * PAR_RESISTANCE) * courant;
                }
            }
            mods.put(DamageModifier.RESISTANCE, reduction);
            courant += reduction;
        }

        if (mods.containsKey(DamageModifier.MAGIC)) {
            double reduction = 0;
            if (courant > 0 && !sansEffets && !etiquette(type, "bypasses_enchantments", false)) {
                EntityEquipment equipement = cible.getEquipment();
                if (equipement != null) {
                    reduction = -courant * reductionEnchantements(equipement.getArmorContents(), cause, hasard, type);
                }
            }
            mods.put(DamageModifier.MAGIC, reduction);
            courant += reduction;
        }

        if (cause != DamageCause.STARVATION && mods.containsKey(DamageModifier.ABSORPTION)) {
            mods.put(DamageModifier.ABSORPTION, -Math.min(cible.getAbsorptionAmount(), courant));
        }
    }

    private static double points(LivingEntity cible) {
        AttributeInstance armure = cible.getAttribute(Attribute.ARMOR);
        double valeur = armure == null ? 0 : armure.getValue();
        if (valeur > 0) {
            return valeur;
        }
        EntityEquipment equipement = cible.getEquipment();
        if (equipement == null) {
            return valeur;
        }
        ItemStack[] pieces = equipement.getArmorContents();
        double total = 0;
        for (int i = 0; i < pieces.length && i < EMPLACEMENTS.length; i++) {
            if (pieces[i] != null) {
                total += somme(pieces[i].getType().getDefaultAttributeModifiers(EMPLACEMENTS[i]).get(Attribute.ARMOR));
            }
        }
        return total;
    }

    private static double somme(Collection<AttributeModifier> modificateurs) {
        double total = 0;
        for (AttributeModifier m : modificateurs) {
            double v = m.getAmount();
            switch (m.getOperation()) {
                case ADD_SCALAR -> total += Math.abs(v);
                case ADD_NUMBER -> total += v;
                case MULTIPLY_SCALAR_1 -> total *= v;
            }
        }
        return total;
    }

    private enum Protection {
        PROTECTION(0.75, Enchantment.PROTECTION, EnumSet.of(DamageCause.CONTACT, DamageCause.ENTITY_ATTACK,
                DamageCause.PROJECTILE, DamageCause.FALL, DamageCause.FIRE, DamageCause.LAVA, DamageCause.BLOCK_EXPLOSION,
                DamageCause.ENTITY_EXPLOSION, DamageCause.LIGHTNING, DamageCause.POISON, DamageCause.MAGIC,
                DamageCause.WITHER, DamageCause.FALLING_BLOCK, DamageCause.THORNS, DamageCause.DRAGON_BREATH,
                DamageCause.HOT_FLOOR, DamageCause.ENTITY_SWEEP_ATTACK)),
        FEU(1.25, Enchantment.FIRE_PROTECTION, EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
                DamageCause.HOT_FLOOR)),
        EXPLOSIONS(1.5, Enchantment.BLAST_PROTECTION, EnumSet.of(DamageCause.ENTITY_EXPLOSION, DamageCause.BLOCK_EXPLOSION)),
        PROJECTILES(1.5, Enchantment.PROJECTILE_PROTECTION, EnumSet.of(DamageCause.PROJECTILE)),
        CHUTE(2.5, Enchantment.FEATHER_FALLING, EnumSet.of(DamageCause.FALL));

        final double facteur;
        final Enchantment enchantement;
        final Set<DamageCause> causes;

        Protection(double facteur, Enchantment enchantement, Set<DamageCause> causes) {
            this.facteur = facteur;
            this.enchantement = enchantement;
            this.causes = causes;
        }

        boolean protege(DamageCause cause, DamageType type) {
            boolean secours = this.causes.contains(cause);
            return switch (this) {
                case PROTECTION -> {
                    Boolean ignore = etiquette(type, "bypasses_enchantments");
                    yield ignore == null ? secours : !ignore;
                }
                case FEU -> etiquette(type, "is_fire", secours);
                case EXPLOSIONS -> etiquette(type, "is_explosion", secours);
                case PROJECTILES -> etiquette(type, "is_projectile", secours);
                case CHUTE -> etiquette(type, "is_fall", secours);
            };
        }

        int points(int niveau) {
            return (int) Math.floor((6 + niveau * niveau) * this.facteur / 3);
        }
    }

    private static final Protection[] PROTECTIONS = Protection.values();

    private static double reductionEnchantements(ItemStack[] pieces, DamageCause cause, boolean hasard, DamageType type) {
        int total = 0;
        for (ItemStack piece : pieces) {
            if (piece == null || piece.getType() == Material.AIR) {
                continue;
            }
            for (Protection p : PROTECTIONS) {
                int niveau = piece.getEnchantmentLevel(p.enchantement);
                if (niveau > 0 && p.protege(cause, type)) {
                    total += p.points(niveau);
                }
            }
        }
        total = Math.min(25, total);
        double multiplicateur = hasard ? ThreadLocalRandom.current().nextDouble(0.5, 1) : 1.0;
        total = (int) Math.ceil(total * multiplicateur);
        total = Math.min(20, total);
        return PAR_POINT * total;
    }
}
