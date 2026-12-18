package org.Cry_Legende.sHCombat;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.sound.Sound;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import org.bukkit.entity.Player;

/**
 * Sons d'attaque coupés (packetevents) : les sons de coup listés ne sont pas envoyés aux joueurs dont le monde les coupe.
 * Classe chargée seulement quand packetevents est là et qu'un monde coupe des sons.
 */
final class MecaSons extends PacketListenerAbstract {

    private final SHCombat plugin;
    private volatile boolean enPanne;
    private PacketListenerCommon inscrit;

    MecaSons(SHCombat plugin) {
        this.plugin = plugin;
    }

    void inscrire() {
        if (this.inscrit == null) {
            this.inscrit = PacketEvents.getAPI().getEventManager().registerListener(this);
        }
    }

    void desinscrire() {
        if (this.inscrit != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(this.inscrit);
            this.inscrit = null;
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (this.enPanne || event.isCancelled()) {
            return;
        }
        Object type = event.getPacketType();
        if (type != PacketType.Play.Server.SOUND_EFFECT && type != PacketType.Play.Server.NAMED_SOUND_EFFECT) {
            return;
        }
        if (!(event.getPlayer() instanceof Player joueur)) {
            return;
        }
        Regles r = this.plugin.mecaniques().regles(joueur);
        if (r == null || !r.sonsCoupes || r.sons.isEmpty()) {
            return;
        }
        try {
            Sound son = new WrapperPlayServerSoundEffect(event).getSound();
            if (son != null && son.getSoundId() != null && r.sons.contains(son.getSoundId().toString())) {
                event.setCancelled(true);
            }
        } catch (RuntimeException | ExceptionInInitializerError e) {
            this.enPanne = true;
            this.plugin.getLogger().warning("Sons d'attaque : paquets de son illisibles, sons laissés au jeu (" + e + ").");
        }
    }
}
