package com.blockpuzzle.ultimate;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import com.unity3d.ads.IUnityAdsInitializationListener;
import com.unity3d.ads.IUnityAdsLoadListener;
import com.unity3d.ads.IUnityAdsShowListener;
import com.unity3d.ads.UnityAds;
import com.unity3d.ads.UnityAdsShowOptions;

public class MainActivity extends AppCompatActivity {

    // Live release ke waqt TEST_MODE ko false karein
    // GAME ID: Unity Dashboard > Project Settings > Game IDs > Android wali ID (aksar 7 digit)
    private static final String UNITY_GAME_ID = "800490974";
    // PLACEMENT IDs: Dashboard > Monetization > Placements/Ad Units me jo EXACT naam ho (capital/small letter bhi same)
    // Default naam: Interstitial_Android aur Rewarded_Android
    private static final String INTERSTITIAL_ID = "BP_Interstitial_Android";
    private static final String REWARDED_ID = "BP_Rewarded_Android";
    private static final boolean TEST_MODE = true;

    private WebView webView;
    private volatile boolean isInterstitialLoaded = false;
    private volatile boolean isRewardedLoaded = false;

    // TEST_MODE me ad ki sahi/galat halat screen par chhota message dikhata hai
    private void debug(final String msg) {
        if (!TEST_MODE) return;
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().getDecorView().setBackgroundColor(Color.parseColor("#0a0630"));

        webView = findViewById(R.id.activity_main_webview);
        webView.setBackgroundColor(Color.parseColor("#0a0630"));
        webView.setWebViewClient(new MyWebViewClient());

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.addJavascriptInterface(new UnityAdsBridge(), "AndroidAds");

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html");
        }

        UnityAds.initialize(this, UNITY_GAME_ID, TEST_MODE, new IUnityAdsInitializationListener() {
            @Override
            public void onInitializationComplete() {
                debug("Unity Ads: init OK");
                loadInterstitial();
                loadRewarded();
            }

            @Override
            public void onInitializationFailed(UnityAds.UnityAdsInitializationError error, String message) {
                isInterstitialLoaded = false;
                isRewardedLoaded = false;
                debug("Unity init FAILED: " + error + " | " + message);
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null) {
                    webView.evaluateJavascript(
                        "if(typeof window.onBack==='function'){window.onBack();}else{window.history.back();}",
                        null
                    );
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) {
            webView.evaluateJavascript("if(typeof window.onAppPause==='function'){window.onAppPause();}", null);
        }
    }

    private void loadInterstitial() {
        isInterstitialLoaded = false;
        UnityAds.load(INTERSTITIAL_ID, new IUnityAdsLoadListener() {
            @Override
            public void onUnityAdsAdLoaded(String placementId) {
                isInterstitialLoaded = true;
                debug("Interstitial ready: " + placementId);
            }

            @Override
            public void onUnityAdsFailedToLoad(String placementId, UnityAds.UnityAdsLoadError error, String message) {
                isInterstitialLoaded = false;
                debug("Interstitial load FAILED [" + placementId + "]: " + error + " | " + message);
            }
        });
    }

    private void loadRewarded() {
        isRewardedLoaded = false;
        UnityAds.load(REWARDED_ID, new IUnityAdsLoadListener() {
            @Override
            public void onUnityAdsAdLoaded(String placementId) {
                isRewardedLoaded = true;
                debug("Rewarded ready: " + placementId);
            }

            @Override
            public void onUnityAdsFailedToLoad(String placementId, UnityAds.UnityAdsLoadError error, String message) {
                isRewardedLoaded = false;
                debug("Rewarded load FAILED [" + placementId + "]: " + error + " | " + message);
            }
        });
    }

    private void notifyInterDone() {
        if (webView != null) {
            webView.post(() -> webView.evaluateJavascript("if(typeof window.onInterDone==='function'){window.onInterDone();}", null));
        }
    }

    private void notifyAdFailed() {
        if (webView != null) {
            webView.post(() -> webView.evaluateJavascript("if(typeof window.onAdFailed==='function'){window.onAdFailed();}", null));
        }
    }

    public void showInterstitialAd() {
        runOnUiThread(() -> {
            if (!isInterstitialLoaded) {
                loadInterstitial();
                notifyInterDone();
                return;
            }
            UnityAds.show(this, INTERSTITIAL_ID, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
                @Override
                public void onUnityAdsShowFailure(String placementId, UnityAds.UnityAdsShowError error, String message) {
                    isInterstitialLoaded = false;
                    debug("Interstitial show FAILED: " + error + " | " + message);
                    loadInterstitial();
                    notifyInterDone();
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
                    notifyInterDone();
                }
            });
        });
    }

    public void showRewardedAd() {
        runOnUiThread(() -> {
            if (!isRewardedLoaded) {
                debug("Rewarded abhi load nahi hua. Dobara load kar raha hun...");
                loadRewarded();
                notifyAdFailed();
                return;
            }
            UnityAds.show(this, REWARDED_ID, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
                @Override
                public void onUnityAdsShowFailure(String placementId, UnityAds.UnityAdsShowError error, String message) {
                    isRewardedLoaded = false;
                    debug("Rewarded show FAILED: " + error + " | " + message);
                    loadRewarded();
                    notifyAdFailed();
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
                    loadRewarded();
                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                        if (webView != null) {
                            webView.post(() -> webView.evaluateJavascript("if(typeof window.onRewardEarned==='function'){window.onRewardEarned();}", null));
                        }
                    } else {
                        notifyAdFailed();
                    }
                }
            });
        });
    }

    private class UnityAdsBridge {
        @JavascriptInterface
        public boolean adsEnabled() {
            return true;
        }

        @JavascriptInterface
        public boolean ready() {
            return isRewardedLoaded;
        }

        @JavascriptInterface
        public boolean interReady() {
            return isInterstitialLoaded;
        }

        @JavascriptInterface
        public void showInterstitial() {
            showInterstitialAd();
        }

        @JavascriptInterface
        public void showRewarded() {
            showRewardedAd();
        }

        @JavascriptInterface
        public void vibrate(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v.vibrate(VibrationEffect.createOneShot(Math.max(10, ms), VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        v.vibrate(Math.max(10, ms));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void share(String text) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Share"));
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void openUrl(String url) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                startActivity(i);
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void exitApp() {
            runOnUiThread(() -> finishAffinity());
        }
    }
}
