# Language packs and game settings

## Change a line locally

Run the physics demo from the repository root with `Language=zh-CN`. Create
`user/i18n/zh-CN/my-changes.json` with UTF-8 text.

```json
{
  "demo.physics.title": "我的物理实验室",
  "physics.tick": "模拟进度：第 {tick} 步"
}
```

Press F5 while debug mode is enabled. The window title and counter change on the next update.
Delete the file and press F5 to return to the shipped translations. Keep the user directory outside
the files replaced by game updates. The engine reads these files locally and never rewrites them.

For hands-free editing, enable both `"debug": true` at the top of the settings file and
`"watchTranslations": true` inside `commonSettings`. The game checks local file metadata once
per second on a worker thread. F5 still forces a reload when an editor preserves timestamps.
Automatic checks are off by default.

## Add a language

The game ships [languages.json](../../resources/i18n/languages.json) and separate
[English](../../resources/i18n/en/demo.json) and [Simplified Chinese](../../resources/i18n/zh-CN/demo.json) packs.
Keep these directories as ordinary files next to the game. Each language directory can have any
number of UTF-8 JSON files, including subdirectories such as `dialogue/chapter01.json`. Keys are global
within a language. Files contain flat string-to-string maps. The filename does not prefix the keys.

For a community pack, create `user/i18n/fr/ui.json` with only the keys you have translated.
An additional `user/i18n/languages.json` can set display names and fallback order.

```json
{
  "languages": {
    "fr": { "name": "Français", "fallback": ["en"], "wordWrap": true },
    "fr-CA": { "name": "Français (Canada)", "fallback": ["fr", "en"] }
  }
}
```

Use consistent language tags in the manifest and directory names. Private IDs such as `x-pirate`
are supported. A language can specify `font` using an ID from `www/fonts/catalog.json`. Omitting it
inherits lower layers. Use `"default"` to restore the game font. Widgets can override the font or
word wrapping explicitly.

## Selection and priority

The `Language` command-line option overrides `commonSettings.language`. A supported explicit choice
wins. With `auto` or an unsupported choice, the engine tries Steam, the system locale, then the
manifest default. Declare `defaultLanguage` alongside its entry in `languages`. If omitted, the first
registered language is the default. Steam aliases such as `schinese` and `english` are still accepted.

For each language the highest priority is the player's pack, followed by enabled mods in reverse order,
the game and the optional engine pack. These paths are relative to the working directory.
The following fields belong in `commonSettings`.

```json
{
  "language": "auto",
  "engineI18nPath": "engine/i18n",
  "textFilePath": "resources/i18n/languages.json",
  "modI18nPaths": ["mods/base/i18n", "mods/extra/i18n"],
  "userI18nPath": "user/i18n"
}
```

The engine and mod paths are optional. An empty `userI18nPath` disables the player layer.
When distributing multiple games, give each game its own user directory. Use a writable location
outside the installation if the game is installed in a protected folder.

* A missing key searches that language's configured fallbacks in order, then the game default.
  Cycles terminate. An explicit empty string displays nothing. A completely absent key displays
  `[key]` and logs a warning once per active selection.
* A duplicate key in one layer is an error. Higher layers can override individual keys.
* On startup an invalid translation file is reported and skipped. A required missing pack or invalid
  game manifest stops startup. Failed reloads preserve the entire previous catalog.
* A missing translation in an otherwise valid mod inherits the matching game translation.
  Deleting an override and reloading restores the lower layer.

## Game code

The Maven artifact is `com.xenoamess.cyan_potion:i18n`. It has no engine, OpenGL or Steam dependencies.
The engine's `base` module supplies it transitively. Import `com.xenoamess.cyan_potion.i18n.I18n` for
the following example.

```java
I18n texts = gameManager.getI18n();
String label = texts.get("menu.continue");
String greeting = texts.format("player.welcome", "name", "Sam");
textBox.setTextKey("inventory.coins", "count", 3);
texts.setLanguage("fr");
gameManager.reloadTranslations();
```

Use stable keys. `get` returns literal text. `format` interprets ICU named arguments,
including plural and select patterns. For example, an English file might contain
`"inventory.coins": "{count, plural, one{# coin} other{# coins}}"`. The language of the resolved
translation controls formatting. If a pattern is invalid, formatting tries the next fallback.
Bind again when arguments change. `setContentString` switches the widget back to literal text.

`GameWindow.setTitleKey` changes the title binding. The window and current font refresh on the game
thread. For custom controls, retain a `LocalizedText` and call `resolve(texts)` during layout.
It caches the result until the catalog or language changes. Use
`resourceManager.localizedPath("audio/opening.ogg")` to search `localized/<tag>/audio/opening.ogg`
under the game's resource root, then the original path. Look up the path again when the language
changes to replace an already loaded asset.

Debug console commands run on the game thread and write diagnostics to the log.

| Command | Result |
| --- | --- |
| `i18n.reload` | Reload files, also available with F5 |
| `i18n.language fr` | Select a language for this session |
| `i18n.language` | List available languages and the current selection |
| `i18n.showKeys` | Toggle visible translation IDs |
| `i18n.source menu.continue` | Show the winning file and value |
| `i18n.missing` | Show missing lookups |
| `i18n.audit` | Check missing keys and ICU parameters against the default language |

## Migrate an existing game

Launchers prefer `.json` and use a same-name `.x8l` file when JSON is absent.
An explicit `SettingFilePath` always wins. See [the RPG configuration](../../settings/RpgModuleDemoSettings.json)
for the native JSON schema. The engine also reads legacy JSON exports with `_attributes`, XML and X8L.
The versioned settings parser and programmatic patches still use an X8L tree internally.

The default translation path is `i18n/languages.json` under the resource root. A game that never
specified a text path can keep `text/text.x8l` until it adds a JSON manifest. Explicit X8L merge or
split files remain supported. The old empty template slots count as missing. Numeric IDs remain strings.

With the engine runtime on the classpath, export a legacy translation file into a new directory.

```text
java -cp "<runtime-classpath>" com.xenoamess.cyan_potion.base.localization.LegacyTranslations resources/text/text.x8l converted
```

The converter refuses an existing destination. Inspect the output and set `textFilePath` to
`converted/languages.json`. The former `DataCenter.getTextStructure().getText(key)` Java API
is replaced by `GameManager.getI18n().get(key)`. Use `setLanguage` with a language tag in place of
`setCurrentLanguage`. For in-memory injection, supply `new I18n(catalog)` to `DataCenter.setI18n`.
