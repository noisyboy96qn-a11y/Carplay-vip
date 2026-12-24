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
