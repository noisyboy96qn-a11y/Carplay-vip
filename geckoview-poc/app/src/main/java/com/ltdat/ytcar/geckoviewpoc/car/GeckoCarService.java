package com.ltdat.ytcar.geckoviewpoc.car;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

/**
 * Legacy Android Auto OEM projection entry point, matching the service model
 * used by the existing YouTube Car APK.
 */
public final class GeckoCarService extends CarActivityService {
    @Override
    public Class<? extends CarActivity> getCarActivity() {
        return GeckoCarActivity.class;
    }
}
