package nz.jed.adbkeeper;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Shares.refresh(this);
        Quiet.start(this);
    }
}
