# Beacon Trail 1.2.0

A client-side Fabric waypoint mod for Minecraft Java Edition. No server installation is needed.

## Add or remove by coordinates

Hold **V** and click **XYZ** in the Waypoints tab. Type or paste three numbers such as `120 70 -80` or `120, 70, -80`. You can enter decimals. The button at the top switches between Overworld and Nether coordinates.

* Choose **Add waypoint** or press Enter. Customize the waypoint, then save it.
* To delete one, enter its coordinates. The matching waypoint appears even if hidden. If several occupy the block, use the arrows to pick one, then **Remove** and **Delete**.

You can also use client-side commands in chat. They use the dimension you are standing in and accept space-separated X, Y, Z numbers. The name after the numbers is optional and can contain spaces.

```text
/beacontrail add 120 70 -80 Mine
/beacontrail remove 120 70 -80
```

The remove command deletes a unique match immediately. If multiple waypoints occupy the block, specify a name, for example `/beacontrail remove 120 70 -80 Mine`, or choose a marker in the XYZ screen. Both removal methods search the block shown in the selected dimension, including converted waypoints.

## Overworld and Nether travel

Waypoints now appear in both dimensions automatically, including waypoints saved with version 1.0.0. Replace the previous Beacon Trail JAR with the matching new one. Your existing waypoint files stay in place.

| Where you saved it | Where you are | X and Z | Example XYZ | Label |
| --- | --- | --- | --- | --- |
| Overworld | Nether | Divide by 8 | (800, 80, 1600) → (100, 80, 200) | `[OW]` |
| Nether | Overworld | Multiply by 8 | (30, 64, −20) → (240, 64, −160) | `[N]` |

The HUD, manager, and editor use the coordinates and distance in the dimension you are visiting. Height (Y) stays the same. The mod keeps the exact saved position, including fractions, and rounds down to the containing block for the XYZ readout. The marker shows the mathematically converted location. Minecraft can place a linked portal a short distance away.

Each marker uses a single saved position. You can rename, recolor, hide or delete it from either dimension. Markers in the End and custom dimensions stay local to that dimension.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for the Minecraft version you play. Loader 0.20.1 was used for testing.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api/versions) for that same game version. The table links to the exact builds used for testing on Fabric's Maven server.
3. Put Fabric API and **one** matching Beacon Trail JAR in the profile's `mods` folder. Launch the Fabric profile.

| Minecraft | Beacon Trail file | Fabric API | Java |
| --- | --- | --- | --- |
| 26.3 | BeaconTrail-26.3.jar | [0.169.4+26.3](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.169.4+26.3/fabric-api-0.169.4+26.3.jar) | 25 |
| 26.2 | BeaconTrail-26.2.jar | [0.161.2+26.2](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.161.2+26.2/fabric-api-0.161.2+26.2.jar) | 25 |
| 1.21.11 | BeaconTrail-1.21.11.jar | [0.141.7+1.21.11](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.141.7+1.21.11/fabric-api-0.141.7+1.21.11.jar) | 21 |

## Controls

* **Tap V** to save your current position. A dot shows the point and its remaining straight-line distance, rounded to the nearest block. Follow the arrow at the edge of the screen to turn toward an off-screen waypoint.
* **Hold V** for about 0.35 seconds to open the manager. You can change this one binding in Options → Controls → Key Binds → Beacon Trail.
* **Click a row** to rename the waypoint, choose one of 10 colors and 5 dot sizes, and set a category. Click **+** beside Category to make a new one. Use **Save** or Enter to apply your changes and Esc to go back.
* **Mark here** opens the editor for your current position. The switch on each row controls its visibility. The **Categories** tab lets you rename and show or hide entire groups. A hidden group overrides individual switches. The default category can be renamed. Deleting another category moves its markers to the default.
* The category list covers the whole world. The HUD hides while a menu is open. In a crowded view, the nearest markers get label space first.

## Storage

Waypoints stay on your computer in `config/beacontrail/` inside the active Minecraft profile. Back up this directory before moving to another profile. A local world's save-folder name or a multiplayer server address determines the JSON filename. Renaming a save folder or connecting through another address gives you a separate list. Reusing an old save-folder name reuses its list.

If a JSON file is unreadable, the mod leaves it untouched and logs its path in `logs/latest.log`. Close Minecraft and restore your backup before continuing.

## Build from source

Use Python 3.10 or newer and a full JDK 25. Ensure `java` and `javac` both point to that JDK. From this folder, run the following command in a terminal.

```sh
python3 build.py
```

On Windows you can use `py build.py`. To build just one version, append its number, for example `python3 build.py 1.21.11`. The first build requires internet access to Mojang and Fabric. The script uses Python's standard library and caches downloads in `.cache`. Set the environment variable `BEACON_CACHE` to choose a different location. Run the build in a fresh writable directory.

The build compiles the shared Java sources in `src` with the matching adapter in `src26` or `src121`, runs the tests in `tests`, and writes the mod JARs to `dist`. The 1.21.11 adapter is compiled for Java 21. The build joins Mojang and Fabric mappings locally and uses Tiny Remapper to convert the 1.21.11 release JAR to Fabric intermediary names. Minecraft and the mapping files are excluded from the source and release packages.
