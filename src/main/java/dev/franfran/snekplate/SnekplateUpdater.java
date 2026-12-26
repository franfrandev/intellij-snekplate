package dev.franfran.snekplate;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.io.HttpRequests;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service(Service.Level.APP)
public final class SnekplateUpdater implements Disposable {
    private static final String RELEASES = "https://api.github.com/repos/franfrandev/snekplate/releases?per_page=100";
    private static final String LAST_CHECK = "dev.franfran.snekplate.lastCheck";
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private final AtomicBoolean installing = new AtomicBoolean();
    private ScheduledFuture<?> timer;
    private Notification pending;
    private boolean disposed;

    static long delay(long last, long now) {
        return last <= 0 || last > now ? 0 : Math.max(0, DAY - (now - last));
    }

    synchronized void start() {
        if (timer != null || disposed) return;
        long last = PropertiesComponent.getInstance().getLong(LAST_CHECK, 0);
        timer = AppExecutorUtil.getAppScheduledExecutorService().scheduleWithFixedDelay(
                this::check, delay(last, System.currentTimeMillis()), DAY, TimeUnit.MILLISECONDS);
    }

    static List<SnekplateUpdate> releases(String target) throws IOException {
        String json = HttpRequests.request(RELEASES).productNameAsUserAgent()
                .connectTimeout(10000).readTimeout(10000).readString();
        return SnekplateUpdate.available(json, target);
    }

    /** Look for a stable update right away, such as after leaving a picked release. */
    void checkNow() {
        AppExecutorUtil.getAppExecutorService().execute(this::check);
    }

    private void check() {
        try {
            var target = SnekplateInstaller.managedTarget();
            if (target.isEmpty() || installing.get() || SnekplateInstaller.picked(target.get())) return;
            PropertiesComponent.getInstance().setValue(LAST_CHECK, Long.toString(System.currentTimeMillis()));
            String current = SnekplateInstaller.active(target.get()).version();
            SnekplateUpdate.latestStable(releases(target.get()), current)
                    .ifPresent(update -> offer(target.get(), current, update));
        } catch (ProcessCanceledException canceled) {
            throw canceled;
        } catch (IOException | RuntimeException e) {
            Logger.getInstance(SnekplateUpdater.class).info("Could not check for Snekplate updates", e);
        }
    }

    private static Notification message(String text, NotificationType type) {
        return NotificationGroupManager.getInstance().getNotificationGroup("Snekplate Updates")
                .createNotification("Snekplate", text, type);
    }

    private synchronized void offer(String target, String current, SnekplateUpdate update) {
        if (disposed || installing.get() || SnekplateInstaller.managedTarget().isEmpty()
                || SnekplateInstaller.picked(target)) return;
        if (pending != null) pending.expire();
        pending = message("Version " + update.version() + " is available. You have " + current + ".", NotificationType.INFORMATION)
                .addAction(NotificationAction.createSimpleExpiring("Install " + update.version(),
                        () -> install(target, update, false, () -> {})))
                .addAction(NotificationAction.createSimpleExpiring("Later", () -> {}));
        pending.notify(null);
    }

    synchronized void install(String target, SnekplateUpdate release, boolean pick, Runnable finished) {
        if (!installing.compareAndSet(false, true)) {
            message("Another installation is running. Try again when it finishes.", NotificationType.WARNING)
                    .notify(null);
            finished.run();
            return;
        }
        if (pending != null) pending.expire();
        new Task.Backgroundable(null, "Installing Snekplate " + release.version(), true) {
            @Override
            public void run(ProgressIndicator indicator) {
                try {
                    SnekplateInstaller.use(target, release, pick, indicator);
                    message("Selected " + release.version() + ". Restart Snekplate in LSP4IJ to use it.",
                            NotificationType.INFORMATION).notify(null);
                } catch (IOException e) {
                    Logger.getInstance(SnekplateUpdater.class).warn("Snekplate installation failed", e);
                    message("Could not install " + release.version() + ". Your previous version is still selected. See the IDE log for details.",
                            NotificationType.ERROR).notify(null);
                }
            }

            @Override public void onFinished() {
                installing.set(false);
                finished.run();
            }
        }.queue();
    }

    @Override
    public synchronized void dispose() {
        disposed = true;
        if (timer != null) timer.cancel(true);
        if (pending != null) pending.expire();
    }
}
