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
- State key completion for `state` and `globalState` inside `data/*/scripts/` JavaScript files.
- World selection from Storyteller debug broadcasts, writing `build.watch.outputWorldDir` to `.stc/overrides.json`.
- A `stc: build --watch` task that builds and deploys the packs when files change.

Condition expressions use the built-in TypeScript and JavaScript language service. The extension builds a virtual JavaScript document with `// @ts-check` and JSDoc type annotations, so expressions are parsed as JavaScript and TypeScript-only syntax is reported as an error. State keys are collected from every `update [global] <key> <value>` and `delete [global] <key>` command in the pack and provided to the expression as typed identifiers. Values are typed as `boolean`, `number` or `string`; integer and decimal values both use `number`. A key updated with conflicting kinds, or only deleted, is typed as `any`. Global keys are available as properties of `global`.

JavaScript files under `data/<namespace>/scripts/` complete the same state keys after `state.` and `globalState.`. Player keys come from `state`, global keys come from `globalState`. Bracket access such as `state["` and `globalState['` also completes keys that are not valid JavaScript identifiers. The completion list refreshes when any `data/*/dialog/` script changes. `editor.scriptCompletion` can disable the completion.

## Configuration

`storyteller.stcPath` sets the `stc` executable:

- Empty: search `PATH` for `stc`.
- Absolute path: use it directly.
- Path with a separator: resolve it against the first workspace folder.
- Command name without a separator: search `PATH` for that name.

The setting applies without reloading the window; changing it restarts the language server.

`editor.lintCondition` in the workspace `stc.json` or `.stc/overrides.json` controls the JavaScript diagnostics for condition expressions. The same value can be set in VS Code as `storyteller.editor.lintCondition` (Storyteller › Editor › Lint Condition). Precedence: workspace folder setting, then workspace setting, then the project config, then the user setting; the default is `true`. `false` disables the diagnostics while completion and hover remain available. The extension walks up from the edited script to the nearest `stc.json`, reads `stc.json` first, then applies matching keys from `.stc/overrides.json`.

`editor.scriptCompletion` controls the state key completion for script functions. The same value can be set in VS Code as `storyteller.editor.scriptCompletion` (Storyteller › Editor › Script Completion). Precedence and project config lookup match `editor.lintCondition`; the default is `true`. The value is read for every completion request, so changes apply without reloading the window.

## Build and watch

Run `Tasks: Run Task` and pick `stc: build --watch` to start `stc build --watch` in the workspace folder. When `build.watch.outputWorldDir` is missing from `stc.json` and `.stc/overrides.json`, the task shows a warning with a `Select World` action; until a world is selected, the packs are written to `build/assets.zip` and `build/data.zip`.

## World selection

With `/st debug` enabled, the Storyteller mod broadcasts the open world name, world directory and game version on `239.255.67.83:25585` through the loopback interface. Run `Storyteller: Select Minecraft World` from the command palette to pick from broadcasts received in the last 10 seconds; the extension writes the selected world directory into `build.watch.outputWorldDir` in the first workspace folder's `.stc/overrides.json`. The path is stored relative to that folder when possible. Broadcasts are only visible when Minecraft runs on the same computer as VS Code.

## Development

```bash
npm install
make -C ../.. stc
```

Open the repository root in VS Code and run the `Run Storyteller LSP Extension` task, or press F5 to start an extension host that opens `testpack/`. The task adds `toolchain/stc` to `PATH`.
