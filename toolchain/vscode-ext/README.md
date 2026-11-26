# Storyteller Dialog LSP

Language support for Storyteller dialog scripts.

## Features

- Semantic highlighting for dialog scripts.
- JavaScript syntax highlighting inside condition expressions through the built-in JavaScript grammar.
- Diagnostics for script syntax, dialog references, flow commands and state keys.
- Go to definition for `goto` and `expect` dialog references.
- Rename for dialog names in dividers and dialog references.
- Document formatting through `stc fmt -`.
- JavaScript completion, hover and diagnostics inside condition expressions.
- World selection from Storyteller debug broadcasts, writing `build.watch.outputWorldDir` to `.stc/overrides.json`.
- A `stc: build --watch` task that builds and deploys the packs when files change.

Condition expressions use the built-in TypeScript and JavaScript language service. The extension builds a virtual JavaScript document with `// @ts-check` and JSDoc type annotations, so expressions are parsed as JavaScript and TypeScript-only syntax is reported as an error. State keys are collected from every `set [global] <key> <value>`, `add`, `sub` and `del` command in the pack, including their `state` forms, and provided to the expression as typed identifiers. Values are typed as `boolean`, `number` or `string`; integer and decimal values both use `number`. A key set with conflicting kinds, or only used by `add`, `sub` or `del`, is typed as `any`; `get` and `size` do not contribute keys. Global keys are available as properties of `global` and as top-level identifiers when the player has no same-named key, matching the runtime fallback. The six frame variables `currentScriptId`, `currentDialogId`, `actionIndex`, `actionTicks`, `sessionIntervalTicks` and `sessionNextActionTick` are declared as optional top-level identifiers.

## Configuration

`storyteller.stcPath` sets the `stc` executable:

- Empty: search `PATH` for `stc`, then use the extension-managed binary in VS Code global storage; if none is installed and `storyteller.autoDownloadStc` is enabled, download the latest release binary from GitHub Releases and verify its SHA-256 checksum against `checksums.txt`.
- Absolute path: use it directly.
- Path with a separator: resolve it against the first workspace folder.
- Command name without a separator: search `PATH` for that name.

`storyteller.autoDownloadStc` (default `true`) controls whether the extension automatically downloads `stc` from GitHub Releases when `storyteller.stcPath` is empty and `stc` is not on `PATH`. Run `Storyteller: Download / Update stc Toolchain` (`storyteller.downloadStc`) from the command palette to download or update the managed binary manually.

The setting applies without reloading the window; changing `storyteller.stcPath` or updating the managed binary restarts the language server.

`editor.lintCondition` in the workspace `stc.json` or `.stc/overrides.json` controls the JavaScript diagnostics for condition expressions. The same value can be set in VS Code as `storyteller.editor.lintCondition` (Storyteller › Editor › Lint Condition). Precedence: workspace folder setting, then workspace setting, then the project config, then the user setting; the default is `true`. `false` disables the diagnostics while completion and hover remain available. The extension walks up from the edited script to the nearest `stc.json`, reads `stc.json` first, then applies matching keys from `.stc/overrides.json`.

## Build and watch

Run `Tasks: Run Task` and pick `stc: build --watch` to start `stc build --watch` in the workspace folder. When `build.watch.outputWorldDir` is missing from `stc.json` and `.stc/overrides.json`, the task shows a warning with a `Select World` action; until a world is selected, the packs are written to `build/assets.zip` and `build/data.zip`.

## World selection

With `/st debug` enabled and `"announceWorld": true` in `config/storyteller.json`, the Storyteller mod broadcasts the open world name, world directory and game version on `239.255.67.83:25585` through the loopback interface. Restart Minecraft after changing the config file. Run `Storyteller: Select Minecraft World` from the command palette to pick from broadcasts received in the last 10 seconds; the extension writes the selected world directory into `build.watch.outputWorldDir` in the first workspace folder's `.stc/overrides.json`. The path is stored relative to that folder when possible. Broadcasts are only visible when Minecraft runs on the same computer as VS Code.

## Development

```bash
npm install
make -C ../.. stc
```

Open the repository root in VS Code and run the `Run Storyteller LSP Extension` task, or press F5 to start an extension host that opens `testpack/`. The task adds `toolchain/stc` to `PATH`.
