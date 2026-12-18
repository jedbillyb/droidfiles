package nz.jed.adbkeeper;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.CalendarContract;

/** Keeps the widget fresh: every 15 min for the list, and whenever the calendar changes. */
public class Sync extends JobService {
    static final int LIST = 1, CALENDAR = 2;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(LIST) == null)
            js.schedule(new JobInfo.Builder(LIST, new ComponentName(c, Sync.class))
                .setPeriodic(15 * 60000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        if (js.getPendingJob(CALENDAR) == null) watch(c);
    }

    private static void watch(Context c) {
        c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(CALENDAR, new ComponentName(c, Sync.class))
            .addTriggerContentUri(new JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI,
                JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(1000).setTriggerContentMaxDelay(10000).build());
    }

    @Override
    public boolean onStartJob(final JobParameters p) {
        if (p.getJobId() == CALENDAR) {
            watch(this); // content triggers fire once, so set the next one first
            Widget.draw(this);
            return false;
        }
        new Thread(new Runnable() {
            public void run() {
                if (Shares.due(Sync.this)) Shares.refresh(Sync.this);
                if (Holdings.due(Sync.this)) Holdings.fetch(Sync.this);
                Chart.draw(Sync.this);
                Notes.sync(Sync.this);
                Widget.draw(Sync.this);
                jobFinished(p, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
