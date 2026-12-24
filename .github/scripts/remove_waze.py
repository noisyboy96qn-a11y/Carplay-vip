from pathlib import Path
import re
import shutil
import sys

root = Path(sys.argv[1] if len(sys.argv) > 1 else "decoded")

# Remove the Waze configuration card from phone settings.
layout = root / "res/layout/phone_home.xml"
text = layout.read_text(encoding="utf-8")
start = '                    <TextView android:text="@string/waze_overlay_title" style="@style/PhoneSectionTitle" />'
end = '                    </LinearLayout>\n                    <TextView android:text="@string/gesture_settings_title" style="@style/PhoneSectionTitle" />'
assert text.count(start) == 1 and text.count(end) == 1, "Could not uniquely find Waze settings card"
a = text.index(start)
b = text.index(end, a)
text = text[:a] + '                    <TextView android:text="@string/gesture_settings_title" style="@style/PhoneSectionTitle" />' + text[b + len(end):]
layout.write_text(text, encoding="utf-8")

# Remove Waze-specific fields and the access-result launcher from MainActivity.
main = root / "smali/com/otonoj1301/ytcar/MainActivity.smali"
text = main.read_text(encoding="utf-8")
text = re.sub(r"(?m)^\.field private pendingWazeHost:Ljava/lang/String;\n", "", text)
text = re.sub(r"(?m)^\.field private wazeSettingsPreview:Lcom/otonoj1301/ytcar/waze/WazeBubbleView;\n", "", text)
text = re.sub(
    r"(?ms)^\.field private final wazeAccessLauncher:Landroidx/activity/result/ActivityResultLauncher;\n    \.annotation[\s\S]*?    \.end annotation\n",
    "",
    text,
)

ctor_start = text.index(".method public constructor <init>()V")
ctor_end = text.index(".end method", ctor_start) + len(".end method")
ctor = text[ctor_start:ctor_end]
launcher_start = "    .line 121\n"
launcher_end = "    .line 134\n"
assert ctor.count(launcher_start) == 1 and ctor.count(launcher_end) == 1, "Could not locate Waze launcher registration"
ra, rb = ctor.index(launcher_start), ctor.index(launcher_end)
ctor = ctor[:ra] + ctor[rb:]
text = text[:ctor_start] + ctor + text[ctor_end:]

# Remove Waze button handlers, display options, preview and slider setup from onCreate.
on_start = text.index(".method protected onCreate(Landroid/os/Bundle;)V")
on_end = text.index(".end method", on_start) + len(".end method")
on_create = text[on_start:on_end]
block_start = "    .line 234\n    sget p1, Lcom/otonoj1301/ytcar/R$id;->waze_connect:I\n"
block_end = "    .line 268\n    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->updateFirstQrImageSetting()V\n"
assert on_create.count(block_start) == 1 and on_create.count(block_end) == 1, "Could not locate Waze onCreate block"
ba, bb = on_create.index(block_start), on_create.index(block_end)
on_create = on_create[:ba] + on_create[bb:]
text = text[:on_start] + on_create + text[on_end:]

# Remove preview release from onDestroy, retaining the branch target for normal teardown.
destroy_start = text.index(".method protected onDestroy()V")
destroy_end = text.index(".end method", destroy_start) + len(".end method")
destroy = text[destroy_start:destroy_end]
destroy = re.sub(
    r"(?ms)\n    \.line 1329\n    :cond_2\n    iget-object v0, p0, Lcom/otonoj1301/ytcar/MainActivity;->wazeSettingsPreview:.*?invoke-virtual \{v0\}, Lcom/otonoj1301/ytcar/waze/WazeBubbleView;->release\(\)V\n",
    "\n    :cond_2\n",
    destroy,
)
text = text[:destroy_start] + destroy + text[destroy_end:]
text = text.replace(
    "    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->updateWazeSettings()V\n",
    "",
)

# Delete Waze-only methods and bridge methods; preserve all normal screens/lifecycle methods.
removed_main_methods = []
method_pattern = re.compile(r"(?ms)^\.method .*?^\.end method\s*")
parts = []
pos = 0
for match in method_pattern.finditer(text):
    parts.append(text[pos:match.start()])
    block = match.group(0)
    header = block.splitlines()[0]
    if "waze" in block.lower():
        if any(name in header for name in [
            "<init>()V",
            "onCreate(Landroid/os/Bundle;)V",
            "onDestroy()V",
            "onResume()V",
            "showSettings()V",
        ]):
            raise RuntimeError("Unexpected Waze code remains in required method: " + header)
        removed_main_methods.append(header.split("(")[0].split()[-1])
    else:
        parts.append(block)
    pos = match.end()
parts.append(text[pos:])
text = "".join(parts)

# Also remove synthetic bridges forwarding into the now-deleted Waze methods.
changed = True
while changed:
    changed = False
    parts = []
    pos = 0
    for match in method_pattern.finditer(text):
        parts.append(text[pos:match.start()])
        block = match.group(0)
        header = block.splitlines()[0]
        if any(("->" + name + "(") in block for name in removed_main_methods):
            removed_main_methods.append(header.split("(")[0].split()[-1])
            changed = True
        else:
            parts.append(block)
        pos = match.end()
    parts.append(text[pos:])
    text = "".join(parts)
main.write_text(text, encoding="utf-8")

# Remove the active bubble view and Waze client from PlayerScreen.
player = root / "smali/com/otonoj1301/ytcar/ui/PlayerScreen.smali"
text = player.read_text(encoding="utf-8")
text = re.sub(r"(?m)^\.field private final wazeBubble:.*\n", "", text)
text = re.sub(r"(?m)^\.field private final wazeClient:.*\n", "", text)

constructor_start = text.index(".method public constructor <init>(Lcom/otonoj1301/ytcar/ui/UiHost;)V")
constructor_end = text.index(".end method", constructor_start) + len(".end method")
constructor = text[constructor_start:constructor_end]
bubble_start = "    .line 195\n    sget v4, Lcom/otonoj1301/ytcar/R$id;->browser_container:I\n"
bubble_end = "    .line 208\n    invoke-direct {p0}, Lcom/otonoj1301/ytcar/ui/PlayerScreen;->wireControls()V\n"
assert constructor.count(bubble_start) == 1 and constructor.count(bubble_end) == 1, "Could not locate PlayerScreen bubble startup"
pa, pb = constructor.index(bubble_start), constructor.index(bubble_end)
constructor = constructor[:pa] + constructor[pb:]
text = text[:constructor_start] + constructor + text[constructor_end:]

# Strip bubble z-order and release calls from still-required PlayerScreen methods.
text = re.sub(
    r"(?m)^\s*\.line \d+\n(?=\s*iget-object [vp]\d+, p0, Lcom/otonoj1301/ytcar/ui/PlayerScreen;->waze)",
    "",
    text,
)
text = re.sub(
    r"(?m)^\s*iget-object [vp]\d+, p0, Lcom/otonoj1301/ytcar/ui/PlayerScreen;->waze[^\n]*\n\s*invoke-virtual \{[vp]\d+\}, Lcom/otonoj1301/ytcar/waze/[^\n]*\n",
    "",
    text,
)

# Remove the Waze-only callback and bridge wrappers that invoke it.
removed_player_methods = []
for match in method_pattern.finditer(text):
    pass
parts = []
pos = 0
for match in method_pattern.finditer(text):
    parts.append(text[pos:match.start()])
    block = match.group(0)
    header = block.splitlines()[0]
    if "waze" in block.lower() or "lambda$new$4(" in block:
        if "<init>(Lcom/otonoj1301/ytcar/ui/UiHost;)V" in header:
            raise RuntimeError("Unexpected Waze code remains in PlayerScreen constructor")
        removed_player_methods.append(header.split("(")[0].split()[-1])
    else:
        parts.append(block)
    pos = match.end()
parts.append(text[pos:])
text = "".join(parts)
player.write_text(text, encoding="utf-8")

# Remove the Waze implementation and its AIDL API classes.
for relative in [
    "smali/com/otonoj1301/ytcar/waze",
    "smali/com/wazemod",
]:
    target = root / relative
    if target.exists():
        shutil.rmtree(target)

# Remove the Waze SeekBar listener.
listener = root / "smali/com/otonoj1301/ytcar/MainActivity$3.smali"
if listener.exists():
    listener.unlink()

# Remove Waze-only helper lambdas, but keep generated R resource-ID classes.
for path in list(root.rglob("*.smali")):
    if path in (main, player):
        continue
    if path.parent == (root / "smali/com/otonoj1301/ytcar") and path.name.startswith("R"):
        continue
    source = path.read_text(encoding="utf-8", errors="ignore")
    if re.search(r"waze|wazemod|WazeMod|WazeOverlay", source, re.I):
        path.unlink()

# Never delete synthetic lambda classes by matching method-name fragments. D8 uses generic
# names such as lambda$new$0 across unrelated classes (including AndroidX ComponentActivity).
# Removing a Waze callback by that heuristic can delete required framework classes and crash
# the Activity constructor. Keep unrelated generated classes; APKTool can safely package them.
required_androidx_lambda = root / "smali/androidx/activity/ComponentActivity$$ExternalSyntheticLambda1.smali"
assert required_androidx_lambda.exists(), "Required AndroidX ComponentActivity synthetic lambda is missing"

# Remove WazeMod package discovery queries from the manifest.
manifest = root / "AndroidManifest.xml"
text = manifest.read_text(encoding="utf-8")
for action in [
    "com.wazemod.api.action.REQUEST_ACCESS",
    "com.wazemod.api.action.BIND",
]:
    pattern = re.compile(
        r'\s*<intent>\s*<action android:name="' + re.escape(action) + r'"\s*/>\s*</intent>'
    )
    text, count = pattern.subn("", text)
    assert count == 1, "Manifest query was not uniquely found: " + action
manifest.write_text(text, encoding="utf-8")

# Keep orphaned Waze preview artwork and its resource ID declarations intact. The settings card and all
# code paths that displayed it have been removed; preserving these inert resource files keeps public.xml
# and the compiled resource table consistent.

# Keep automatic YouTube launch on app startup.
launcher_marker = """    .line 292
    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->showTermsIfNeeded()V

    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->requestInitialPermissions()V

    return-void
.end method"""
launcher_replacement = """    .line 292
    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->showTermsIfNeeded()V

    invoke-direct {p0}, Lcom/otonoj1301/ytcar/MainActivity;->requestInitialPermissions()V

    const-string v0, "https://m.youtube.com/"
    invoke-direct {p0, v0}, Lcom/otonoj1301/ytcar/MainActivity;->openService(Ljava/lang/String;)V

    return-void
.end method"""
text = main.read_text(encoding="utf-8")
if text.count(launcher_marker) == 1:
    text = text.replace(launcher_marker, launcher_replacement, 1)
elif 'const-string v0, "https://m.youtube.com/"' not in text:
    raise SystemExit("Could not safely add/preserve YouTube-first launcher behavior")
main.write_text(text, encoding="utf-8")

# Validate that Waze code and package calls are gone, without removing inert R resource IDs.
remaining = []
for path in root.rglob("*.smali"):
    source = path.read_text(encoding="utf-8", errors="ignore")
    if re.search(r"Lcom/otonoj1301/ytcar/waze/|Lcom/wazemod/api/", source):
        remaining.append(str(path.relative_to(root)))
assert not remaining, "Waze bytecode references remain: " + ", ".join(remaining)
main_text = main.read_text(encoding="utf-8")
player_text = player.read_text(encoding="utf-8")
assert not re.search(r"waze|wazemod", main_text + player_text, re.I)
assert "waze_connect" not in layout.read_text(encoding="utf-8")
assert "com.wazemod.api.action" not in manifest.read_text(encoding="utf-8")
assert "https://m.youtube.com/" in main_text
assert ".method public destroy()V" in player_text, "PlayerScreen.destroy() was unexpectedly removed"
print("Waze bubble and connection feature removed.")
print("MainActivity Waze methods/bridges removed:", len(removed_main_methods))
print("PlayerScreen Waze methods/bridges removed:", len(removed_player_methods))


# Upgrade YouTube ad handling to a conservative hybrid model.
# The in-page Skip engine is authoritative; request filtering is only a selective
# third-party GET subresource layer and never blocks top-level navigation.
bridge = root / "assets/player-bridge.js"
js = bridge.read_text(encoding="utf-8")

js = js.replace(
    "if (host.indexOf('youtube.com') < 0) return;",
    "if (!(host === 'youtube.com' || host.endsWith('.youtube.com'))) return;"
)
js = js.replace(
    "ytm-promoted-sparkles-web-renderer, ytm-ad-slot-renderer, ytd-ad-slot-renderer, ytm-banner-promo-renderer, .ytp-ad-overlay-container, .ytp-ad-message-container { display: none !important; }",
    "ytm-promoted-sparkles-web-renderer, ytm-ad-slot-renderer, ytd-ad-slot-renderer, ytm-banner-promo-renderer { display: none !important; }"
)

old_audio_flag = "    var wasAdMuted = false;"
new_audio_flag = """    // Ad handling never changes mute/volume or seeks the media element.
    // This preserves the user's audio and playback choices.
    var adState = 'NORMAL';
    var adPlayer = null;
    var adStartedAt = 0;
    var adAttempts = 0;
    var lastSkipAttemptAt = 0;
    var verifyUntil = 0;
    var adObserver = null;
    var observedAdPlayer = null;
    var adCheckScheduled = false;
    var skipButtonDetectedForAd = false;
    var skipAttemptsLimitLogged = false;
    var maxSkipAttempts = 4;
    var skipRetryDelayMs = 1200;
    var skipVerifyDelayMs = 1800;"""
assert js.count(old_audio_flag) == 1, "Could not locate old ad-audio state"
js = js.replace(old_audio_flag, new_audio_flag, 1)

start = js.index("    function handleYoutubeAds() {")
end = js.index("    function handleVoiceSearchAutoPlay()", start)
new_engine = r"""    function getYouTubePlayer() {
      return document.getElementById('movie_player') ||
        document.querySelector('.html5-video-player');
    }

    function isYouTubeAdActive(player) {
      return !!(player && player.classList &&
        (player.classList.contains('ad-showing') ||
         player.classList.contains('ad-interrupting')));
    }

    function isSkipButtonUsable(element, player) {
      if (!element || element.disabled ||
          element.getAttribute('aria-disabled') === 'true') return false;
      if (element.isConnected === false) return false;

      // Reject controls hidden by any ancestor, not just the button itself.
      var node = element;
      while (node) {
        if (node.hidden || node.getAttribute('aria-hidden') === 'true' ||
            (node.hasAttribute && node.hasAttribute('inert'))) return false;
        var style;
        try { style = window.getComputedStyle(node); } catch (e) { return false; }
        if (!style || style.display === 'none' || style.visibility === 'hidden' ||
            parseFloat(style.opacity) <= 0.01 || style.pointerEvents === 'none') return false;
        if (node === player) break;
        node = node.parentElement;
      }

      var rect;
      try { rect = element.getBoundingClientRect(); } catch (e) { return false; }
      return !!(rect && rect.width > 1 && rect.height > 1);
    }

    function findYouTubeSkipButton(player) {
      if (!player || !player.querySelectorAll) return null;
      var nodes = player.querySelectorAll(
        '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, ' +
        '.ytp-ad-skip-button-slot button, button, [role="button"]'
      );
      for (var i = 0; i < nodes.length; i++) {
        var element = nodes[i];
        var classes = typeof element.className === 'string'
          ? element.className : (element.getAttribute('class') || '');
        var labelParts = [
          element.getAttribute('aria-label') || '',
          element.getAttribute('title') || '',
          element.textContent || ''
        ].map(function (value) {
          return value.toLowerCase().replace(/\s+/g, ' ').trim();
        });
        var knownClass = /(^|\s)(ytp-ad-skip-button|ytp-ad-skip-button-modern|ytp-skip-ad-button)(\s|$)/.test(classes);
        // Vietnamese YouTube UI may show only "Bỏ qua", without the word "quảng cáo".
        // Match each label source independently to avoid missing it because attributes were concatenated.
        var explicitLabel = labelParts.some(function (value) {
          return /^(?:skip(?:\s+ads?)?|bỏ\s+qua(?:\s+quảng\s+cáo)?|bo\s+qua(?:\s+quang\s+cao)?)$/i.test(value);
        });
        if ((knownClass || explicitLabel) && isSkipButtonUsable(element, player)) return element;
      }
      return null;
    }

    function publishAdState() {
      try {
        window.__YTCarAdState = adState;
        if (window.__YTCarAdDiagnostics) window.__YTCarAdDiagnostics.state = adState;
      } catch (e) {}
    }

    // In-memory counters + console diagnostics; no cookies or persistent storage.
    function recordAdDiagnostic(eventName, detail) {
      try {
        var stats = window.__YTCarAdDiagnostics;
        if (!stats) {
          stats = {
            adDetected: 0,
            skipButtonFound: 0,
            skipClick: 0,
            skipClickError: 0,
            skipClickNoEffect: 0,
            retryLimitReached: 0,
            adEnded: 0,
            state: adState
          };
          window.__YTCarAdDiagnostics = stats;
        }
        stats[eventName] = (stats[eventName] || 0) + 1;
        stats.lastEvent = eventName;
        stats.lastAt = Date.now();
        stats.lastDetail = detail ? String(detail).slice(0, 120) : '';
        stats.state = adState;
        if (window.console && typeof window.console.debug === 'function') {
          window.console.debug('[YTCar Ads]', eventName, stats.lastDetail);
        }
      } catch (e) {}
    }

    function finishAd() {
      adState = 'AD_ENDED';
      adPlayer = null;
      adAttempts = 0;
      verifyUntil = 0;
      recordAdDiagnostic('adEnded', 'durationMs=' + Math.max(0, Date.now() - adStartedAt));
      skipButtonDetectedForAd = false;
      skipAttemptsLimitLogged = false;
      publishAdState();
      adState = 'NORMAL';
      publishAdState();
    }

    function processYoutubeAdSkip() {
      var player = getYouTubePlayer();
      if (!player) return;
      observeYouTubeAdPlayer(player);
      var now = Date.now();
      var active = isYouTubeAdActive(player);

      if (!active) {
        if (adState !== 'NORMAL') finishAd();
        return;
      }

      if (adPlayer !== player || adState === 'NORMAL' || adState === 'AD_ENDED') {
        adPlayer = player;
        adState = 'AD_DETECTED';
        adStartedAt = now;
        adAttempts = 0;
        lastSkipAttemptAt = 0;
        verifyUntil = 0;
        skipButtonDetectedForAd = false;
        skipAttemptsLimitLogged = false;
        recordAdDiagnostic('adDetected', location.hostname);
        publishAdState();
        adState = 'WAITING_SKIP';
        publishAdState();
      }

      if (adState === 'VERIFY_RESULT') {
        if (now < verifyUntil) return;
        recordAdDiagnostic('skipClickNoEffect', 'attempt=' + adAttempts);
        adState = 'WAITING_SKIP';
        publishAdState();
      }

      if (adState !== 'WAITING_SKIP') return;
      if (adAttempts >= maxSkipAttempts) {
        if (!skipAttemptsLimitLogged) {
          skipAttemptsLimitLogged = true;
          recordAdDiagnostic('retryLimitReached', 'attempts=' + adAttempts);
        }
        return;
      }
      if (lastSkipAttemptAt && now - lastSkipAttemptAt < skipRetryDelayMs) return;

      var skipButton = findYouTubeSkipButton(player);
      if (!skipButton) return;
      if (!skipButtonDetectedForAd) {
        skipButtonDetectedForAd = true;
        recordAdDiagnostic('skipButtonFound', 'attempt=' + (adAttempts + 1));
      }

      // Click only an enabled, visible YouTube skip control. Never seek the ad video.
      adAttempts += 1;
      lastSkipAttemptAt = now;
      verifyUntil = now + skipVerifyDelayMs;
      adState = 'SKIP_ATTEMPT';
      publishAdState();
      try {
        skipButton.click();
        recordAdDiagnostic('skipClick', 'attempt=' + adAttempts);
      } catch (e) {
        recordAdDiagnostic('skipClickError', e && e.message ? e.message : 'click failed');
        adState = 'WAITING_SKIP';
        publishAdState();
        return;
      }
      adState = 'VERIFY_RESULT';
      publishAdState();
    }

    function scheduleYouTubeAdCheck() {
      if (adCheckScheduled) return;
      adCheckScheduled = true;
      var run = function () {
        adCheckScheduled = false;
        processYoutubeAdSkip();
      };
      if (window.requestAnimationFrame) window.requestAnimationFrame(run);
      else window.setTimeout(run, 0);
    }

    function observeYouTubeAdPlayer(player) {
      if (!window.MutationObserver || observedAdPlayer === player) return;
      if (adObserver) {
        try { adObserver.disconnect(); } catch (e) {}
      }
      observedAdPlayer = player;
      adObserver = new MutationObserver(scheduleYouTubeAdCheck);
      try {
        adObserver.observe(player, {
          attributes: true,
          attributeFilter: ['class', 'disabled', 'aria-disabled'],
          childList: true,
          subtree: true
        });
      } catch (e) {
        adObserver = null;
        observedAdPlayer = null;
      }
    }

"""
js = js[:start] + new_engine + js[end:]

old_calls = """      handleYoutubeAds();
      handleAutoUnmute();"""
assert js.count(old_calls) == 1, "Could not locate old ad-handler calls"
js = js.replace(old_calls, "      processYoutubeAdSkip();", 1)

# Remove the legacy auto-unmute routine separately; it sits after auto-fullscreen.
auto_unmute_start = js.index("    function handleAutoUnmute() {")
auto_unmute_end = js.index("    function handleDisableCaptions()", auto_unmute_start)
js = js[:auto_unmute_start] + js[auto_unmute_end:]
old_timer_end = """      handleAutoFullscreen();
    }, 250);"""
assert js.count(old_timer_end) == 1, "Could not locate YouTube enhancement timer"
js = js.replace(old_timer_end, """      handleAutoFullscreen();
    }, 600);""", 1)

bridge.write_text(js, encoding="utf-8");

# YouTube-scoped native request filtering.
# BrowserClient records the page host on the UI-thread onPageStarted callback;
# shouldInterceptRequest may run on a worker thread and only reads that volatile field.
helper = root / "smali/com/otonoj1301/ytcar/mod/MediaButtonHelper.smali"
smali = helper.read_text(encoding="utf-8")
method_re = re.compile(
    r"(?ms)^\.method public static shouldInterceptAd\(Landroid/webkit/WebResourceRequest;\)Landroid/webkit/WebResourceResponse;\s.*?^\.end method"
)
assert len(method_re.findall(smali)) == 1, "Could not uniquely locate shouldInterceptAd"
replacement = """.method public static shouldInterceptAd(Ljava/lang/String;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;
    .locals 7

    if-eqz p0, :return_null
    if-eqz p1, :return_null

    # Only filter requests when this BrowserClient is showing a YouTube page.
    invoke-static {p0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isYouTubePageHost(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :return_null

    # Never intercept the main document or non-GET requests.
    invoke-interface {p1}, Landroid/webkit/WebResourceRequest;->isForMainFrame()Z
    move-result v0
    if-nez v0, :return_null

    invoke-interface {p1}, Landroid/webkit/WebResourceRequest;->getMethod()Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :return_null
    const-string v1, "GET"
    invoke-virtual {v0, v1}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :return_null

    invoke-interface {p1}, Landroid/webkit/WebResourceRequest;->getUrl()Landroid/net/Uri;
    move-result-object v0
    if-eqz v0, :return_null
    invoke-virtual {v0}, Landroid/net/Uri;->getHost()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isBlockedAdHost(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :return_null

    # Return a small, explicit HTTP 204 response for confirmed ad-host requests.
    new-instance v0, Landroid/webkit/WebResourceResponse;
    const-string v1, "text/plain"
    const-string v2, "utf-8"
    const/16 v3, 0xcc
    const-string v4, "No Content"
    invoke-static {}, Ljava/util/Collections;->emptyMap()Ljava/util/Map;
    move-result-object v5
    new-instance v6, Ljava/io/ByteArrayInputStream;
    const/4 p0, 0x0
    new-array p0, p0, [B
    invoke-direct {v6, p0}, Ljava/io/ByteArrayInputStream;-><init>([B)V
    invoke-direct/range {v0 .. v6}, Landroid/webkit/WebResourceResponse;-><init>(Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/util/Map;Ljava/io/InputStream;)V
    return-object v0

    :return_null
    const/4 v0, 0x0
    return-object v0
.end method
"""
smali = method_re.sub(lambda match: replacement.rstrip(), smali, count=1)

# Strict exact-host or subdomain matching; URL text and query strings are never searched.
smali += """

.method private static isYouTubePageHost(Ljava/lang/String;)Z
    .locals 2

    if-eqz p0, :not_youtube
    invoke-virtual {p0}, Ljava/lang/String;->toLowerCase()Ljava/lang/String;
    move-result-object p0

    const-string v0, "youtube.com"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :youtube

    const-string v0, "youtube-nocookie.com"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-eqz v1, :not_youtube

    :youtube
    const/4 v0, 0x1
    return v0

    :not_youtube
    const/4 v0, 0x0
    return v0
.end method

.method private static isBlockedAdHost(Ljava/lang/String;)Z
    .locals 2

    if-eqz p0, :not_blocked
    invoke-virtual {p0}, Ljava/lang/String;->toLowerCase()Ljava/lang/String;
    move-result-object p0

    const-string v0, "doubleclick.net"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "googlesyndication.com"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "googleadservices.com"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.com"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.co.uk"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.de"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.fr"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.ca"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.com.vn"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.co.in"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.com.au"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :blocked

    const-string v0, "adservice.google.co.jp"
    invoke-static {p0, v0}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    move-result v1
    if-eqz v1, :not_blocked

    :blocked
    const/4 v0, 0x1
    return v0

    :not_blocked
    const/4 v0, 0x0
    return v0
.end method

.method private static isHostOrSubdomain(Ljava/lang/String;Ljava/lang/String;)Z
    .locals 2

    if-eqz p0, :no_match
    if-eqz p1, :no_match

    invoke-virtual {p0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-nez v0, :match

    const-string v0, "."
    invoke-virtual {v0, p1}, Ljava/lang/String;->concat(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-virtual {p0, v0}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :no_match

    :match
    const/4 v0, 0x1
    return v0

    :no_match
    const/4 v0, 0x0
    return v0
.end method
"""
# The helper's static method reads the host captured onPageStarted by this BrowserClient.
browser_client = root / "smali/com/otonoj1301/ytcar/ui/PlayerScreen$BrowserClient.smali"
browser_text = browser_client.read_text(encoding="utf-8")
field_marker = ".field private final tab:Lcom/otonoj1301/ytcar/ui/PlayerScreen$BrowserTab;"
assert browser_text.count(field_marker) == 1, "Could not locate BrowserClient instance fields"
browser_text = browser_text.replace(
    field_marker,
    ".field private volatile currentPageHost:Ljava/lang/String;\n" + field_marker,
    1
)

method_marker = ".method public onPageStarted(Landroid/webkit/WebView;Ljava/lang/String;Landroid/graphics/Bitmap;)V\n    .locals 1\n"
assert browser_text.count(method_marker) == 1, "Could not uniquely locate BrowserClient.onPageStarted"
host_update = """    const/4 v0, 0x0
    iput-object v0, p0, Lcom/otonoj1301/ytcar/ui/PlayerScreen$BrowserClient;->currentPageHost:Ljava/lang/String;
    if-eqz p2, :ytcar_host_ready
    invoke-static {p2}, Landroid/net/Uri;->parse(Ljava/lang/String;)Landroid/net/Uri;
    move-result-object v0
    if-eqz v0, :ytcar_host_ready
    invoke-virtual {v0}, Landroid/net/Uri;->getHost()Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :ytcar_host_ready
    invoke-virtual {v0}, Ljava/lang/String;->toLowerCase()Ljava/lang/String;
    move-result-object v0
    iput-object v0, p0, Lcom/otonoj1301/ytcar/ui/PlayerScreen$BrowserClient;->currentPageHost:Ljava/lang/String;
    :ytcar_host_ready
"""
browser_text = browser_text.replace(method_marker, method_marker + host_update, 1)

old_call = "invoke-static {p2}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->shouldInterceptAd(Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;"
new_call = """iget-object v0, p0, Lcom/otonoj1301/ytcar/ui/PlayerScreen$BrowserClient;->currentPageHost:Ljava/lang/String;
    invoke-static {v0, p2}, Lcom/otonoj1301/ytcar/mod/MediaButtonHelper;->shouldInterceptAd(Ljava/lang/String;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;"""
assert browser_text.count(old_call) == 1, "Could not uniquely locate BrowserClient shouldInterceptRequest call"
browser_text = browser_text.replace(old_call, new_call, 1)
browser_client.write_text(browser_text, encoding="utf-8")
helper.write_text(smali, encoding="utf-8")

assert "handleAutoUnmute" not in js, "Old auto-unmute handler remains"
assert "handleYoutubeAds" not in js, "Old ad handler remains"
assert "currentTime = v.duration" not in js, "Unsafe forced ad seeking remains"
assert "processYoutubeAdSkip" in js
assert "YTCarAdDiagnostics" in js
assert "isBlockedAdHost" in smali
assert "isYouTubePageHost" in smali
assert "shouldInterceptAd(Ljava/lang/String;Landroid/webkit/WebResourceRequest;)" in browser_text
assert "currentPageHost" in browser_text
assert "skipClickNoEffect" in js
print("Hybrid ad engine installed: state machine + DOM observer + diagnostics.")
print("Native filter is YouTube-scoped, exact-host, GET-subresource only, with 204 response.")
