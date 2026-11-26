package command

import (
	"encoding/json"
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

type generatedMetadata struct {
	Pack map[string]json.RawMessage `json:"pack"`
}

func TestBuildExportsSkillAnimationAndPreservesServerEvents(t *testing.T) {
	const animation = `{"animations":{"wave":{"bones":{},"timeline":{"0.425":["storyteller:emit raise","storyteller:emit wave"]}}}}`
	dir := createWorkspace(t, map[string]string{
		"pack.json":                         validPackMetadata,
		"assets/demo/lang/en_us.json":         "{}",
		"data/demo/animation/guard/wave.json": animation,
	})
	if output, err := runCommand(t, "build", dir); err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	if data["data/demo/animation/guard/wave.json"] != animation {
		t.Fatal("server animation lost its ordered timeline")
	}
	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	client := assets["assets/demo/geckolib/animations/guard/wave.json"]
	if !strings.Contains(client, `"0.425":"storyteller:emit raise\nstoryteller:emit wave"`) {
		t.Fatalf("unexpected client timeline %s", client)
	}
	target := filepath.Join(dir, "assets/demo/geckolib/animations/guard/wave.animation.json")
	if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(target, []byte(animation), 0o644); err != nil {
		t.Fatal(err)
	}
	if _, err := runCommand(t, "build", dir); err == nil || !strings.Contains(err.Error(), "conflicts with") {
		t.Fatalf("expected conflicting animation names, got %v", err)
	}
}

func TestBuildCreatesArchives(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
	})

	output, err := runCommand(t, "build", dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	if !strings.Contains(output, filepath.Join(dir, "build", "assets.zip")) {
		t.Fatalf("unexpected output %q", output)
	}

	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	if got := assets["assets/demo/lang/en_us.json"]; got != "{}\n" {
		t.Fatalf("unexpected asset content %q", got)
	}
	if _, exists := assets["data/demo/dialog/start.txt"]; exists {
		t.Fatal("resource pack contains data files")
	}
	var assetMetadata generatedMetadata
	if err := json.Unmarshal([]byte(assets["pack.mcmeta"]), &assetMetadata); err != nil {
		t.Fatal(err)
	}
	if string(assetMetadata.Pack["min_format"]) != `[97,1]` {
		t.Fatalf("unexpected resource pack min_format %s", assetMetadata.Pack["min_format"])
	}
	if string(assetMetadata.Pack["max_format"]) != `[97,1]` {
		t.Fatalf("unexpected resource pack max_format %s", assetMetadata.Pack["max_format"])
	}
	if string(assetMetadata.Pack["description"]) != `"Example pack"` {
		t.Fatalf("unexpected resource pack description %s", assetMetadata.Pack["description"])
	}
	if _, exists := assetMetadata.Pack["resourcepack"]; exists {
		t.Fatal("resource pack metadata contains the workspace section")
	}

	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	if got := data["data/demo/dialog/start.txt"]; got != "Hello\n" {
		t.Fatalf("unexpected data content %q", got)
	}
	if _, exists := data["assets/demo/lang/en_us.json"]; exists {
		t.Fatal("data pack contains asset files")
	}
	var dataMetadata generatedMetadata
	if err := json.Unmarshal([]byte(data["pack.mcmeta"]), &dataMetadata); err != nil {
		t.Fatal(err)
	}
	if string(dataMetadata.Pack["min_format"]) != `[121,0]` {
		t.Fatalf("unexpected data pack min_format %s", dataMetadata.Pack["min_format"])
	}
	if string(dataMetadata.Pack["max_format"]) != `[121,0]` {
		t.Fatalf("unexpected data pack max_format %s", dataMetadata.Pack["max_format"])
	}
	if string(dataMetadata.Pack["description"]) != `"Example pack"` {
		t.Fatalf("unexpected data pack description %s", dataMetadata.Pack["description"])
	}
	if _, exists := dataMetadata.Pack["datapack"]; exists {
		t.Fatal("data pack metadata contains the workspace section")
	}
}

func TestBuildDeploysToMinecraftRoot(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
	})
	packName := filepath.Base(dir)
	minecraft := t.TempDir()
	worldDir := filepath.Join(minecraft, "saves", "Test World")
	resourceDir := filepath.Join(minecraft, "resourcepacks", packName)
	dataDir := filepath.Join(worldDir, "datapacks", packName)
	if err := os.MkdirAll(filepath.Join(dataDir, "data"), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dataDir, "data", "stale.txt"), []byte("stale"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dataDir, "keep.txt"), []byte("keep"), 0o644); err != nil {
		t.Fatal(err)
	}

	output, err := runCommand(t, "build", "--world", worldDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	if !strings.Contains(output, resourceDir) || !strings.Contains(output, dataDir) {
		t.Fatalf("unexpected output %q", output)
	}
	if _, err := os.Stat(filepath.Join(dir, "build")); !errors.Is(err, fs.ErrNotExist) {
		t.Fatal("deployment created the workspace build directory")
	}

	content, err := os.ReadFile(filepath.Join(resourceDir, "assets", "demo", "lang", "en_us.json"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "{}\n" {
		t.Fatalf("unexpected asset content %q", content)
	}
	content, err = os.ReadFile(filepath.Join(dataDir, "data", "demo", "dialog", "start.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "Hello\n" {
		t.Fatalf("unexpected data content %q", content)
	}
	if _, err := os.Stat(filepath.Join(dataDir, "data", "stale.txt")); !errors.Is(err, fs.ErrNotExist) {
		t.Fatal("stale data file was not removed")
	}
	content, err = os.ReadFile(filepath.Join(dataDir, "keep.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "keep" {
		t.Fatalf("unrelated file was modified: %q", content)
	}

	encoded, err := os.ReadFile(filepath.Join(resourceDir, "pack.mcmeta"))
	if err != nil {
		t.Fatal(err)
	}
	var resourceMetadata generatedMetadata
	if err := json.Unmarshal(encoded, &resourceMetadata); err != nil {
		t.Fatal(err)
	}
	if string(resourceMetadata.Pack["min_format"]) != `[97,1]` {
		t.Fatalf("unexpected resource pack min_format %s", resourceMetadata.Pack["min_format"])
	}
	encoded, err = os.ReadFile(filepath.Join(dataDir, "pack.mcmeta"))
	if err != nil {
		t.Fatal(err)
	}
	var dataMetadata generatedMetadata
	if err := json.Unmarshal(encoded, &dataMetadata); err != nil {
		t.Fatal(err)
	}
	if string(dataMetadata.Pack["min_format"]) != `[121,0]` {
		t.Fatalf("unexpected data pack min_format %s", dataMetadata.Pack["min_format"])
	}
}

func TestBuildRejectsInvalidWorldDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
	})
	minecraft := t.TempDir()
	outsideSaves := filepath.Join(minecraft, "worlds", "Test World")
	if err := os.MkdirAll(outsideSaves, 0o755); err != nil {
		t.Fatal(err)
	}
	if _, err := runCommand(t, "build", "--world", outsideSaves, dir); err == nil {
		t.Fatal("expected build to fail for a world outside saves")
	}
	if _, err := runCommand(t, "build", "--world", filepath.Join(minecraft, "saves", "Missing"), dir); err == nil {
		t.Fatal("expected build to fail for a missing world")
	}
}

func TestBuildUsesConfiguredDataDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                   validPackMetadata,
		"assets/demo/lang/en_us.json":   "{}\n",
		"scripts/demo/dialog/start.txt": "Hello\n",
		"stc.json":                      `{"pack.dataDirectory":"scripts"}`,
	})
	output, err := runCommand(t, "build", dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	if got := data["data/demo/dialog/start.txt"]; got != "Hello\n" {
		t.Fatalf("unexpected data content %q", got)
	}
	if _, exists := data["scripts/demo/dialog/start.txt"]; exists {
		t.Fatal("data pack contains the source directory name")
	}
}

func TestBuildUsesSourceDirectories(t *testing.T) {
	dir := createWorkspace(t, map[string]string{"pack.json": validPackMetadata})
	assetsDir := createWorkspace(t, map[string]string{"demo/lang/en_us.json": "{}\n"})
	dataDir := createWorkspace(t, map[string]string{"demo/dialog/start.txt": "Hello\n"})
	output, err := runCommand(t, "build", "--assets", assetsDir, "--data", dataDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	if got := assets["assets/demo/lang/en_us.json"]; got != "{}\n" {
		t.Fatalf("unexpected asset content %q", got)
	}
	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	if got := data["data/demo/dialog/start.txt"]; got != "Hello\n" {
		t.Fatalf("unexpected data content %q", got)
	}
}

func TestBuildDataFlagOverridesConfiguredDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"scripts/demo/dialog/old.txt": "Old\n",
		"stc.json":                    `{"pack.dataDirectory":"scripts"}`,
	})
	dataDir := createWorkspace(t, map[string]string{"demo/dialog/new.txt": "New\n"})
	output, err := runCommand(t, "build", "--data", dataDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	if got := data["data/demo/dialog/new.txt"]; got != "New\n" {
		t.Fatalf("unexpected data content %q", got)
	}
	if _, exists := data["data/demo/dialog/old.txt"]; exists {
		t.Fatal("data pack contains scripts from the configured directory")
	}
}

func TestBuildUsesConfiguredAssetsDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                    validPackMetadata,
		"resources/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":     "Hello\n",
		"stc.json":                       `{"pack.assetsDirectory":"resources"}`,
	})
	output, err := runCommand(t, "build", dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	if got := assets["assets/demo/lang/en_us.json"]; got != "{}\n" {
		t.Fatalf("unexpected asset content %q", got)
	}
	if _, exists := assets["resources/demo/lang/en_us.json"]; exists {
		t.Fatal("resource pack contains the source directory name")
	}
}

func TestBuildAssetsFlagOverridesConfiguredDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                  validPackMetadata,
		"resources/demo/lang/old.json": "{}\n",
		"data/demo/dialog/start.txt":   "Hello\n",
		"stc.json":                     `{"pack.assetsDirectory":"resources"}`,
	})
	assetsDir := createWorkspace(t, map[string]string{"demo/lang/new.json": "{}\n"})
	output, err := runCommand(t, "build", "--assets", assetsDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	if got := assets["assets/demo/lang/new.json"]; got != "{}\n" {
		t.Fatalf("unexpected asset content %q", got)
	}
	if _, exists := assets["assets/demo/lang/old.json"]; exists {
		t.Fatal("resource pack contains files from the configured directory")
	}
}

func TestBuildDeployUsesSourceDirectories(t *testing.T) {
	dir := createWorkspace(t, map[string]string{"pack.json": validPackMetadata})
	assetsDir := createWorkspace(t, map[string]string{"demo/lang/en_us.json": "{}\n"})
	dataDir := createWorkspace(t, map[string]string{"demo/dialog/start.txt": "Hello\n"})
	minecraft := t.TempDir()
	worldDir := filepath.Join(minecraft, "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	packName := filepath.Base(dir)
	output, err := runCommand(t, "build", "--world", worldDir, "--assets", assetsDir, "--data", dataDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	content, err := os.ReadFile(filepath.Join(minecraft, "resourcepacks", packName, "assets", "demo", "lang", "en_us.json"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "{}\n" {
		t.Fatalf("unexpected asset content %q", content)
	}
	content, err = os.ReadFile(filepath.Join(worldDir, "datapacks", packName, "data", "demo", "dialog", "start.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "Hello\n" {
		t.Fatalf("unexpected data content %q", content)
	}
}

func TestBuildDeployUsesConfiguredDataDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                   validPackMetadata,
		"assets/demo/lang/en_us.json":   "{}\n",
		"scripts/demo/dialog/start.txt": "Hello\n",
		"stc.json":                      `{"pack.dataDirectory":"scripts"}`,
	})
	minecraft := t.TempDir()
	worldDir := filepath.Join(minecraft, "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	packName := filepath.Base(dir)
	if _, err := runCommand(t, "build", "--world", worldDir, dir); err != nil {
		t.Fatal(err)
	}
	content, err := os.ReadFile(filepath.Join(worldDir, "datapacks", packName, "data", "demo", "dialog", "start.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "Hello\n" {
		t.Fatalf("unexpected data content %q", content)
	}
}

func TestBuildWatchUsesConfiguredWorld(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
		"stc.json":                    "{}",
		".stc/overrides.json":         `{"build.watch.outputWorldDir":"play/saves/Test World"}`,
	})
	worldDir := filepath.Join(dir, "play", "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	packName := filepath.Base(dir)
	outputs, err := buildWorkspace(buildOptions{root: dir, packName: packName, watch: true})
	if err != nil {
		t.Fatal(err)
	}
	expected := []string{
		filepath.Join(dir, "play", "resourcepacks", packName),
		filepath.Join(worldDir, "datapacks", packName),
	}
	if len(outputs) != len(expected) || outputs[0] != expected[0] || outputs[1] != expected[1] {
		t.Fatalf("unexpected outputs %v", outputs)
	}
	if _, err := os.Stat(filepath.Join(dir, "build")); !errors.Is(err, fs.ErrNotExist) {
		t.Fatal("watch deployment created the workspace build directory")
	}
}

func TestBuildWithoutWatchIgnoresConfiguredWorld(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
		"stc.json":                    "{}",
		".stc/overrides.json":         `{"build.watch.outputWorldDir":"play/saves/Test World"}`,
	})
	worldDir := filepath.Join(dir, "play", "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	outputs, err := buildWorkspace(buildOptions{root: dir, packName: filepath.Base(dir)})
	if err != nil {
		t.Fatal(err)
	}
	if len(outputs) != 2 || outputs[0] != filepath.Join(dir, "build", "assets.zip") || outputs[1] != filepath.Join(dir, "build", "data.zip") {
		t.Fatalf("unexpected outputs %v", outputs)
	}
	if _, err := os.Stat(filepath.Join(dir, "play", "resourcepacks")); !errors.Is(err, fs.ErrNotExist) {
		t.Fatal("plain build deployed to the configured world")
	}
}

func TestBuildWatchWithoutConfiguredWorldBuildsArchives(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
		"stc.json":                    "{}",
	})
	outputs, err := buildWorkspace(buildOptions{root: dir, packName: filepath.Base(dir), watch: true})
	if err != nil {
		t.Fatal(err)
	}
	if len(outputs) != 2 || outputs[0] != filepath.Join(dir, "build", "assets.zip") || outputs[1] != filepath.Join(dir, "build", "data.zip") {
		t.Fatalf("unexpected outputs %v", outputs)
	}
}

func TestBuildWatchReloadsWorldConfig(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
		"stc.json":                    "{}",
		".stc/overrides.json":         `{"build.watch.outputWorldDir":"first/saves/World A"}`,
	})
	first := filepath.Join(dir, "first", "saves", "World A")
	second := filepath.Join(dir, "second", "saves", "World B")
	for _, world := range []string{first, second} {
		if err := os.MkdirAll(world, 0o755); err != nil {
			t.Fatal(err)
		}
	}
	packName := filepath.Base(dir)
	if _, err := buildWorkspace(buildOptions{root: dir, packName: packName, watch: true}); err != nil {
		t.Fatal(err)
	}
	overrides := filepath.Join(dir, ".stc", "overrides.json")
	if err := os.WriteFile(overrides, []byte(`{"build.watch.outputWorldDir":"second/saves/World B"}`), 0o644); err != nil {
		t.Fatal(err)
	}
	outputs, err := buildWorkspace(buildOptions{root: dir, packName: packName, watch: true})
	if err != nil {
		t.Fatal(err)
	}
	expected := []string{
		filepath.Join(dir, "second", "resourcepacks", packName),
		filepath.Join(second, "datapacks", packName),
	}
	if len(outputs) != len(expected) || outputs[0] != expected[0] || outputs[1] != expected[1] {
		t.Fatalf("unexpected outputs %v", outputs)
	}
}

func TestBuildRejectsMalformedConfig(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
		"stc.json":                    `{"pack.dataDirectory":5}`,
	})
	if _, err := runCommand(t, "build", dir); err == nil {
		t.Fatal("expected build to fail for a malformed config")
	}
}

func TestBuildRequiresPackDirectories(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":            validPackMetadata,
		"assets/demo/file.txt": "content\n",
	})
	if _, err := runCommand(t, "build", dir); err == nil {
		t.Fatal("expected build to fail without data directory")
	}
}

func TestBuildCopiesTargetSpecificMetadata(t *testing.T) {
	const metadataWithExtras = `{
		"pack": {
			"description": "Example pack",
			"resourcepack": {"min_format": [97, 1], "max_format": [97, 1]},
			"datapack": {"min_format": [121, 0], "max_format": [121, 0]}
		},
		"features": {"enabled": ["minecraft:bundle"]},
		"filter": {"block": [{"namespace": "minecraft", "path": "recipe/.*"}]},
		"overlays": {"entries": [{"directory": "overlay_v2", "formats": 48}]},
		"language": {"en_custom": {"name": "Custom English", "region": "World", "bidirectional": false}}
	}`
	dir := createWorkspace(t, map[string]string{
		"pack.json":                   metadataWithExtras,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
	})
	if output, err := runCommand(t, "build", dir); err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	assets := readArchive(t, filepath.Join(dir, "build", "assets.zip"))
	var assetRoot map[string]json.RawMessage
	if err := json.Unmarshal([]byte(assets["pack.mcmeta"]), &assetRoot); err != nil {
		t.Fatal(err)
	}
	if _, exists := assetRoot["features"]; exists {
		t.Fatal("resource pack metadata should not contain features")
	}
	for _, key := range []string{"pack", "filter", "overlays", "language"} {
		if _, exists := assetRoot[key]; !exists {
			t.Fatalf("resource pack metadata missing %s", key)
		}
	}

	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))
	var dataRoot map[string]json.RawMessage
	if err := json.Unmarshal([]byte(data["pack.mcmeta"]), &dataRoot); err != nil {
		t.Fatal(err)
	}
	if _, exists := dataRoot["language"]; exists {
		t.Fatal("data pack metadata should not contain language")
	}
	for _, key := range []string{"pack", "features", "filter", "overlays"} {
		if _, exists := dataRoot[key]; !exists {
			t.Fatalf("data pack metadata missing %s", key)
		}
	}

	minecraft := t.TempDir()
	worldDir := filepath.Join(minecraft, "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	if output, err := runCommand(t, "build", "--world", worldDir, dir); err != nil {
		t.Fatalf("world build failed: %v (%s)", err, output)
	}
	packName := filepath.Base(dir)
	deployedAssetMeta, err := os.ReadFile(filepath.Join(minecraft, "resourcepacks", packName, "pack.mcmeta"))
	if err != nil {
		t.Fatal(err)
	}
	var deployedAssetRoot map[string]json.RawMessage
	if err := json.Unmarshal(deployedAssetMeta, &deployedAssetRoot); err != nil {
		t.Fatal(err)
	}
	if _, exists := deployedAssetRoot["features"]; exists {
		t.Fatal("deployed resource pack metadata should not contain features")
	}
	if _, exists := deployedAssetRoot["language"]; !exists {
		t.Fatal("deployed resource pack metadata missing language")
	}
	deployedDataMeta, err := os.ReadFile(filepath.Join(worldDir, "datapacks", packName, "pack.mcmeta"))
	if err != nil {
		t.Fatal(err)
	}
	var deployedDataRoot map[string]json.RawMessage
	if err := json.Unmarshal(deployedDataMeta, &deployedDataRoot); err != nil {
		t.Fatal(err)
	}
	if _, exists := deployedDataRoot["language"]; exists {
		t.Fatal("deployed data pack metadata should not contain language")
	}
	if _, exists := deployedDataRoot["features"]; !exists {
		t.Fatal("deployed data pack metadata missing features")
	}
}

func TestBuildOmitsAbsentOptionalMetadata(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.json":                   validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/dialog/start.txt":  "Hello\n",
	})
	if output, err := runCommand(t, "build", dir); err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	for _, archivePath := range []string{
		filepath.Join(dir, "build", "assets.zip"),
		filepath.Join(dir, "build", "data.zip"),
	} {
		archive := readArchive(t, archivePath)
		var root map[string]json.RawMessage
		if err := json.Unmarshal([]byte(archive["pack.mcmeta"]), &root); err != nil {
			t.Fatal(err)
		}
		for _, key := range []string{"features", "filter", "overlays", "language"} {
			if _, exists := root[key]; exists {
				t.Fatalf("%s should not contain %s when omitted", archivePath, key)
			}
		}
	}
}
