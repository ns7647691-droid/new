package com.blockpuzzle.ultimate;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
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

    private WebView webView;
    private StartAppAd interstitialAd;
    private StartAppAd rewardedAd;
    private volatile boolean isInterstitialLoaded = false;
    private volatile boolean isRewardedLoaded = false;
    private final Handler retryHandler = new Handler(Looper.getMainLooper());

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

        webView.addJavascriptInterface(new AndroidAdsBridge(), "AndroidAds");

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html");
        }

        StartAppSDK.initParams(this, STARTIO_APP_ID)
                .setReturnAdsEnabled(false)
                .setCallback(() -> {
                    StartAppSDK.setTestAdsEnabled(TEST_MODE);
                    debug("Start.io: init OK");
                    loadInterstitial();
                    loadRewarded();
                })
                .init();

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
        super.onDestroy();
    }

    private void loadInterstitial() {
        isInterstitialLoaded = false;
        interstitialAd = new StartAppAd(this);
        interstitialAd.loadAd(StartAppAd.AdMode.AUTOMATIC, new AdEventListener() {
            @Override
            public void onReceiveAd(Ad ad) {
                isInterstitialLoaded = true;
                debug("Interstitial ready");
            }

            @Override
            public void onFailedToReceiveAd(Ad ad) {
                isInterstitialLoaded = false;
                debug("Interstitial load FAILED");
                retryHandler.postDelayed(() -> loadInterstitial(), 5000);
            }
        });
    }

    private void loadRewarded() {
        isRewardedLoaded = false;
        rewardedAd = new StartAppAd(this);
        rewardedAd.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, new AdEventListener() {
            @Override
            public void onReceiveAd(Ad ad) {
                isRewardedLoaded = true;
                debug("Rewarded ready");
            }

            @Override
            public void onFailedToReceiveAd(Ad ad) {
                isRewardedLoaded = false;
                debug("Rewarded load FAILED");
                retryHandler.postDelayed(() -> loadRewarded(), 5000);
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
            if (interstitialAd == null || !isInterstitialLoaded) {
                loadInterstitial();
                notifyInterDone();
                return;
            }
            isInterstitialLoaded = false;
            interstitialAd.showAd(new AdDisplayListener() {
                @Override
                public void adHidden(Ad ad) {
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
