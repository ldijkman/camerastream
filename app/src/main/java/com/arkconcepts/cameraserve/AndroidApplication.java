package com.arkconcepts.cameraserve;

import android.app.Application;
import android.content.IntentFilter;

public class AndroidApplication extends Application {
    private static AndroidApplication instance;

    public static AndroidApplication getInstance(){
        return instance;
    }

    @Override
    public void onCreate(){
        super.onCreate();
        instance = this;
        // Android 7+ no longer sends network changes to receivers in the manifest
        try {
            registerReceiver(new ConnectivityChangeReceiver(), new IntentFilter("android.net.conn.CONNECTIVITY_CHANGE"));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
