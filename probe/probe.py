"""Manual probe: fetch real responses the app depends on. Prints a short report."""
import json, os, httpx
out = "probe_out"; os.makedirs(out, exist_ok=True)
c = httpx.Client(timeout=20, follow_redirects=True, headers={"User-Agent": "GameLibrary/1.0"})
def get(name, url, params=None, save=True, head=False):
    try:
        r = c.head(url) if head else c.get(url, params=params)
        print(f"{r.status_code} {name} {r.headers.get('content-type','')} {len(r.content) if not head else r.headers.get('content-length')}")
        if save and not head:
            open(f"{out}/{name}", "wb").write(r.content)
        return r
    except Exception as e:
        print("ERR", name, type(e).__name__)
for appid in (413150, 1145360, 730, 1091500, 431960):
    get(f"appdetails_{appid}.json", "https://store.steampowered.com/api/appdetails", {"appids": appid, "l": "english"})
    get(f"steamspy_{appid}.json", "https://steamspy.com/api.php", {"request": "appdetails", "appid": appid})
    for kind in ("library_600x900.jpg", "header.jpg", "capsule_184x69.jpg"):
        get(f"img_{appid}_{kind}", f"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{appid}/{kind}", head=True)
get("dlc_basic.json", "https://store.steampowered.com/api/appdetails", {"appids": 1196590, "filters": "basic"})
get("owned_nokey.json", "https://api.steampowered.com/IPlayerService/GetOwnedGames/v1/", {"steamid": "76561197960287930"})
get("release_latest.json", "https://api.github.com/repos/EmotionalLeaves/Charger/releases/latest")
