package org.enthusia.events.event;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import org.enthusia.events.EnthusiaEventsPlugin;

import java.time.LocalDateTime;
import java.util.List;

@SuppressWarnings("PMD.NullAssignment")
public final class EventScheduler {

    private final EnthusiaEventsPlugin plugin;
    private final EventManager eventManager;
    private BukkitTask task;

    public EventScheduler(EnthusiaEventsPlugin plugin, EventManager eventManager) {
        this.plugin = plugin;
        this.eventManager = eventManager;
    }

    public void start() {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void restart() {
        start();
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void tick() {
        LocalDateTime now = LocalDateTime.now();
        if (plugin.getConfig().getBoolean("schedule.enabled", false)) {
            int voteSecond = plugin.getConfig().getInt("schedule.hourly-vote-second", 0);
            // One heads-up a minute before the hourly vote (audit F6), so
            // players mid-activity can wrap up; the vote prompt itself is
            // the T-0 signal. Only when a vote will actually open — with a
            // session running, the scheduled vote queues instead and the
            // warning would be a lie.
            if (now.getMinute() == 59 && now.getSecond() == voteSecond
                    && eventManager.session() == null) {
                Bukkit.broadcastMessage(plugin.messages().format("vote-warning",
                        java.util.Map.of("time", "1 minute")));
            }
            if (now.getMinute() == 0 && now.getSecond() == voteSecond) {
                eventManager.startScheduledVote();
            }
        }
        List<Integer> chatMinutes = plugin.getConfig().getIntegerList("schedule.chat-event-minutes");
        if (chatMinutes.contains(now.getMinute()) && now.getSecond() == 0) {
            plugin.getLogger().fine("Chat event hook triggered at " + now);
        }
    }
}
