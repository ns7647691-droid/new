package com.blockpuzzle.ultimate;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import com.unity3d.ads.IUnityAdsInitializationListener;
import com.unity3d.ads.IUnityAdsLoadListener;
import com.unity3d.ads.IUnityAdsShowListener;
import com.unity3d.ads.UnityAds;
import com.unity3d.ads.UnityAdsShowOptions;

public class MainActivity extends AppCompatActivity {

    // Live release ke waqt TEST_MODE ko false karein
    private static final String UNITY_GAME_ID = "800490974";
    private static final String INTERSTITIAL_ID = "bb2fb6c0-c7ac-42bd-9c72-afafdc74d03b";
    private static final String REWARDED_ID = "bb2fb6c0-c7ac-42bd-9c72-afafdc74d03b";
    private static final boolean TEST_MODE = true;

    private WebView webView;
    private boolean isInterstitialLoaded = false;
    private boolean isRewardedLoaded = false;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.activity_main_webview);
        webView.setBackgroundColor(Color.parseColor("#0b0f19"));
        webView.setWebViewClient(new MyWebViewClient());

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);

        webView.addJavascriptInterface(new UnityAdsBridge(), "AndroidAds");

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html");
        }

        UnityAds.initialize(this, UNITY_GAME_ID, TEST_MODE, new IUnityAdsInitializationListener() {
            @Override
            public void onInitializationComplete() {
                loadInterstitial();
                loadRewarded();
            }

            @Override
            public void onInitializationFailed(UnityAds.UnityAdsInitializationError error, String message) {
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void loadInterstitial() {
        isInterstitialLoaded = false;
        UnityAds.load(INTERSTITIAL_ID, new IUnityAdsLoadListener() {
            @Override
            public void onUnityAdsAdLoaded(String placementId) {
                isInterstitialLoaded = true;
            }

            @Override
            public void onUnityAdsFailedToLoad(String placementId, UnityAds.UnityAdsLoadError error, String message) {
                isInterstitialLoaded = false;
            }
        });
    }

    private void loadRewarded() {
        isRewardedLoaded = false;
        UnityAds.load(REWARDED_ID, new IUnityAdsLoadListener() {
            @Override
            public void onUnityAdsAdLoaded(String placementId) {
                isRewardedLoaded = true;
            }

            @Override
            public void onUnityAdsFailedToLoad(String placementId, UnityAds.UnityAdsLoadError error, String message) {
                isRewardedLoaded = false;
            }
        });
    }

    public void showInterstitialAd() {
        runOnUiThread(() -> {
            if (!isInterstitialLoaded) {
                loadInterstitial();
                return;
            }
            UnityAds.show(this, INTERSTITIAL_ID, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
                @Override
                public void onUnityAdsShowFailure(String placementId, UnityAds.UnityAdsShowError error, String message) {
                    isInterstitialLoaded = false;
                    loadInterstitial();
                }

                @Override
                public void onUnityAdsShowStart(String placementId) {
                    isInterstitialLoaded = false;
                }

                @Override
                public void onUnityAdsShowClick(String placementId) {
                }

                @Override
                public void onUnityAdsShowComplete(String placementId, UnityAds.UnityAdsShowCompletionState state) {
                    isInterstitialLoaded = false;
                    loadInterstitial();
                }
            });
        });
    }

    public void showRewardedAd() {
        runOnUiThread(() -> {
            if (!isRewardedLoaded) {
                loadRewarded();
                return;
            }
            UnityAds.show(this, REWARDED_ID, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
                @Override
                public void onUnityAdsShowFailure(String placementId, UnityAds.UnityAdsShowError error, String message) {
                    isRewardedLoaded = false;
                    loadRewarded();
                }

                @Override
                public void onUnityAdsShowStart(String placementId) {
                    isRewardedLoaded = false;
                }

                @Override
                public void onUnityAdsShowClick(String placementId) {
                }

                @Override
                public void onUnityAdsShowComplete(String placementId, UnityAds.UnityAdsShowCompletionState state) {
                    isRewardedLoaded = false;
                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                        webView.post(() -> webView.evaluateJavascript("if(window.onRewardEarned){window.onRewardEarned();}", null));
                    }
                    loadRewarded();
                }
            });
        });
    }

    private class UnityAdsBridge {
        @JavascriptInterface
        public void showInterstitial() {
            showInterstitialAd();
        }

        @JavascriptInterface
        public void showRewarded() {
            showRewardedAd();
        }

        @JavascriptInterface
        public boolean ready() {
            return isRewardedLoaded || isInterstitialLoaded;
        }

        @JavascriptInterface
        public boolean interReady() {
            return isInterstitialLoaded;
        }

        @JavascriptInterface
        public boolean adsEnabled() {
            return true;
        }
    }
}
