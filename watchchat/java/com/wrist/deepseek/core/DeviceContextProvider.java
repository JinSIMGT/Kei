package com.wrist.deepseek.core;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Provides local time and the system's cached location on demand without waking location providers. */
public final class DeviceContextProvider {
    private final Context context;

    public DeviceContextProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    public String current() throws JSONException {
        long now = System.currentTimeMillis();
        JSONObject result = new JSONObject();
        result.put("datetime", formatDateTime(now));
        result.put("timezone", TimeZone.getDefault().getID());
        result.put("weekday", new SimpleDateFormat("EEEE", Locale.SIMPLIFIED_CHINESE)
                .format(new Date(now)));
        result.put("location", latestLocation(now));
        return result.toString();
    }

    private JSONObject latestLocation(long now) throws JSONException {
        boolean hasCoarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasFine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!hasCoarse && !hasFine) {
            return new JSONObject().put("status", "permission_required");
        }

        LocationManager manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) return new JSONObject().put("status", "unavailable");

        final List<String> providers;
        try {
            providers = manager.getProviders(true);
        } catch (SecurityException e) {
            return new JSONObject().put("status", "permission_required");
        }
        if (providers == null || providers.isEmpty()) {
            return new JSONObject().put("status", "location_disabled");
        }

        Location latest = null;
        for (String provider : providers) {
            try {
                Location candidate = manager.getLastKnownLocation(provider);
                if (candidate != null && (latest == null
                        || candidate.getElapsedRealtimeNanos() > latest.getElapsedRealtimeNanos())) {
                    latest = candidate;
                }
            } catch (SecurityException e) {
                // Other enabled providers may still expose an allowed cached location.
            }
        }
        if (latest == null) return new JSONObject().put("status", "unavailable");

        long ageMillis = latest.getElapsedRealtimeNanos() > 0L
                ? Math.max(0L, (SystemClock.elapsedRealtimeNanos()
                - latest.getElapsedRealtimeNanos()) / 1_000_000L)
                : Math.max(0L, now - latest.getTime());
        JSONObject location = new JSONObject()
                .put("latitude", roundCoordinate(latest.getLatitude()))
                .put("longitude", roundCoordinate(latest.getLongitude()))
                .put("accuracy_m", latest.hasAccuracy() ? Math.round(latest.getAccuracy()) : JSONObject.NULL)
                .put("age_s", ageMillis / 1000L);
        return location;
    }

    private static String formatDateTime(long timeMillis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
        format.setTimeZone(TimeZone.getDefault());
        String value = format.format(new Date(timeMillis));
        int offset = value.length() - 2;
        return value.substring(0, offset) + ":" + value.substring(offset);
    }

    private static double roundCoordinate(double coordinate) {
        return Math.round(coordinate * 100_000.0) / 100_000.0;
    }

}
