package com.blockpuzzle.ultimate;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.startapp.sdk.adsbase.Ad;
import com.startapp.sdk.adsbase.StartAppAd;
import com.startapp.sdk.adsbase.StartAppSDK;
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener;
import com.startapp.sdk.adsbase.adlisteners.AdEventListener;

public class MainActivity extends AppCompatActivity {

    // Live release se pehle TEST_MODE = false karein
    private static final String STARTIO_APP_ID = "181183411";
    private static final boolean TEST_MODE = false;

    // Ad load retry: 5s, 10s, 20s, 40s, 60s... aur 6 fail ke baad ruk jata hai.
    // Net band ho to retry hota hi nahi; net wapas aate hi ek baar load hota hai.
    private static final int MAX_FAILS = 6;
    private static final long BUSY_TIMEOUT_MS = 30000L;

    private WebView webView;
    private StartAppAd interstitialAd;
    private StartAppAd rewardedAd;
    private volatile boolean isInterstitialLoaded = false;
    private volatile boolean isRewardedLoaded = false;
    private volatile boolean sdkReady = false;

    private final Handler retryHandler = new Handler(Looper.getMainLooper());
    private int interFails = 0, rewFails = 0;
    private boolean interBusy = false, rewBusy = false;
    private long interBusyAt = 0, rewBusyAt = 0;
    private ConnectivityManager.NetworkCallback netCallback;
    private String lastMsg = "";
    private long lastMsgAt = 0;

    // Sirf TEST_MODE me dikhta hai, aur wahi message 15 sec tak dobara nahi aata
    private void debug(final String msg) {
        if (!TEST_MODE) return;
        long now = System.currentTimeMillis();
        if (msg.equals(lastMsg) && now - lastMsgAt < 15000L) return;
        lastMsg = msg;
        lastMsgAt = now;
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network n = cm.getActiveNetwork();
                if (n == null) return false;
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true; // permission na ho to bhi ad load try karo
        }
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

        webView.addJavascriptInterface(new AndroidAdsBridge(), "AndroidAds");

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html");
        }

        StartAppSDK.initParams(this, STARTIO_APP_ID)
                .setReturnAdsEnabled(false)
                .setCallback(() -> {
                    StartAppSDK.setTestAdsEnabled(TEST_MODE);
                    sdkReady = true;
                    debug("Start.io: init OK");
                    loadInterstitial();
                    loadRewarded();
                })
                .init();

        // Net wapas aate hi ek baar ads load karo
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                netCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        runOnUiThread(() -> {
                            interFails = 0;
                            rewFails = 0;
                            loadInterstitial();
                            loadRewarded();
                        });
                    }
                };
                cm.registerNetworkCallback(
                        new NetworkRequest.Builder()
                                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                                .build(),
                        netCallback);
            }
        } catch (Exception e) {
            netCallback = null;
        }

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
    protected void onResume() {
        super.onResume();
        if (interstitialAd != null) {
            interstitialAd.onResume();
        }
        if (rewardedAd != null) {
            rewardedAd.onResume();
        }
        // App wapas khulte hi jo ad loaded nahi hai use dobara try karo
        if (!isInterstitialLoaded) {
            interFails = 0;
            loadInterstitial();
        }
        if (!isRewardedLoaded) {
            rewFails = 0;
            loadRewarded();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (interstitialAd != null) {
            interstitialAd.onPause();
        }
        if (rewardedAd != null) {
            rewardedAd.onPause();
        }
        if (webView != null) {
            webView.evaluateJavascript("if(typeof window.onAppPause==='function'){window.onAppPause();}", null);
        }
    }

    @Override
    protected void onDestroy() {
        retryHandler.removeCallbacksAndMessages(null);
        if (netCallback != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(netCallback);
            } catch (Exception ignored) {
            }
            netCallback = null;
        }
        super.onDestroy();
    }

    // Load fail hone par: offline ho to chup rehta hai, warna dheere-dheere retry karta hai
    private void scheduleRetry(final boolean inter) {
        int f = inter ? ++interFails : ++rewFails;
        if (!isOnline()) return;
        if (f > MAX_FAILS) return;
        long delay = Math.min(60000L, 5000L << Math.min(f - 1, 4));
        retryHandler.postDelayed(() -> {
            if (inter) loadInterstitial(); else loadRewarded();
        }, delay);
    }

    private void loadInterstitial() {
        if (!sdkReady || isInterstitialLoaded) return;
        long now = System.currentTimeMillis();
        if (interBusy && now - interBusyAt < BUSY_TIMEOUT_MS) return;
        if (!isOnline()) return;
        interBusy = true;
        interBusyAt = now;
        interstitialAd = new StartAppAd(this);
        interstitialAd.loadAd(StartAppAd.AdMode.AUTOMATIC, new AdEventListener() {
            @Override
            public void onReceiveAd(Ad ad) {
                interBusy = false;
                interFails = 0;
                isInterstitialLoaded = true;
                debug("Interstitial ready");
            }

            @Override
            public void onFailedToReceiveAd(Ad ad) {
                interBusy = false;
                isInterstitialLoaded = false;
                if (isOnline()) debug("Interstitial load FAILED");
                scheduleRetry(true);
            }
        });
    }

    private void loadRewarded() {
        if (!sdkReady || isRewardedLoaded) return;
        long now = System.currentTimeMillis();
        if (rewBusy && now - rewBusyAt < BUSY_TIMEOUT_MS) return;
        if (!isOnline()) return;
        rewBusy = true;
        rewBusyAt = now;
        rewardedAd = new StartAppAd(this);
        rewardedAd.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, new AdEventListener() {
            @Override
            public void onReceiveAd(Ad ad) {
                rewBusy = false;
                rewFails = 0;
                isRewardedLoaded = true;
                debug("Rewarded ready");
            }

            @Override
            public void onFailedToReceiveAd(Ad ad) {
                rewBusy = false;
                isRewardedLoaded = false;
                if (isOnline()) debug("Rewarded load FAILED");
                scheduleRetry(false);
            }
        });
    }

    private void notifyInterDone() {
        if (webView != null) {
            webView.post(() -> webView.evaluateJavascript("if(typeof window.onInterDone==='function'){window.onInterDone();}", null));
        }
    }

    // Sirf tab bulao jab player ne khud ad dabaya ho (load fail par kabhi nahi)
    private void notifyAdFailed() {
        if (webView != null) {
            webView.post(() -> webView.evaluateJavascript("if(typeof window.onAdFailed==='function'){window.onAdFailed();}", null));
        }
    }

    public void showInterstitialAd() {
        runOnUiThread(() -> {
            if (interstitialAd == null || !isInterstitialLoaded) {
                interFails = 0;
                loadInterstitial();
                notifyInterDone();
                return;
            }
            isInterstitialLoaded = false;
            interstitialAd.showAd(new AdDisplayListener() {
                @Override
                public void adHidden(Ad ad) {
                    interFails = 0;
                    loadInterstitial();
                    notifyInterDone();
                }

                @Override
                public void adDisplayed(Ad ad) {
                }

                @Override
                public void adClicked(Ad ad) {
                }

                @Override
                public void adNotDisplayed(Ad ad) {
                    debug("Interstitial not displayed");
                    interFails = 0;
                    loadInterstitial();
                    notifyInterDone();
                }
            });
        });
    }

    public void showRewardedAd() {
        runOnUiThread(() -> {
            if (rewardedAd == null || !isRewardedLoaded) {
                debug("Rewarded abhi load nahi hua. Dobara load kar raha hun...");
                rewFails = 0;
                loadRewarded();
                notifyAdFailed();
                return;
            }
            isRewardedLoaded = false;
            final boolean[] rewardGranted = {false};

            rewardedAd.setVideoListener(() -> rewardGranted[0] = true);

            rewardedAd.showAd(new AdDisplayListener() {
                @Override
                public void adHidden(Ad ad) {
                    rewFails = 0;
                    loadRewarded();
                    if (rewardGranted[0]) {
                        if (webView != null) {
                            webView.post(() -> webView.evaluateJavascript("if(typeof window.onRewardEarned==='function'){window.onRewardEarned();}", null));
                        }
                    } else {
                        notifyAdFailed();
                    }
                }

                @Override
                public void adDisplayed(Ad ad) {
                }

                @Override
                public void adClicked(Ad ad) {
                }

                @Override
                public void adNotDisplayed(Ad ad) {
                    debug("Rewarded not displayed");
                    rewFails = 0;
                    loadRewarded();
                    notifyAdFailed();
                }
            });
        });
    }

    private class AndroidAdsBridge {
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

