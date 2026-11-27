# cyan_potion_rpg_module

RPG module for cyan_potion game engine.

## Launch a game

Start from your game's working directory with the RPG module, its runtime dependencies, and your game's classes on the classpath. Pass `SettingFilePath` as one argument to select your configuration.

```powershell
java -cp "<runtime-classpath>" com.xenoamess.cyan_potion.rpg_module.ForceEntrance "SettingFilePath=path/to/game-settings.x8l"
```

When the argument is omitted, the launcher looks for a game-supplied `settings/RpgModuleSettings.x8l` in the working directory. The repository's bundled demo has its own configuration and launcher. [RPG demo](../demo/README.md#rpg-demo)

-----XenoAmess
