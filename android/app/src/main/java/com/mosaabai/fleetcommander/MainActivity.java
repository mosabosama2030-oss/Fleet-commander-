package com.mosaabai.fleetcommander;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(FleetAssistantPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
