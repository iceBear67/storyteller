package command

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

const itemRewriteItem = `{"base":"minecraft:paper","model":"demo:note","components":{"minecraft:custom_data":{"quest":"note"}}}`

func decodeObject(t *testing.T, content string) map[string]any {
	t.Helper()
	var value any
	if err := json.Unmarshal([]byte(content), &value); err != nil {
		t.Fatal(err)
	}
	object, ok := value.(map[string]any)
	if !ok {
		t.Fatalf("expected an object, got %T", value)
	}
	return object
}

func TestBuildRewritesItemReferences(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                     validPackMetadata,
		"assets/demo/lang/en_us.json":     "{}\n",
		"data/demo/item/note.json":        itemRewriteItem,
		"data/demo/recipe/note.json":      `{"type":"minecraft:crafting_shapeless","ingredients":["#demo:note","minecraft:ink_sac"],"result":"#demo:note"}`,
		"data/demo/loot_table/chest.json": `{"pools":[{"entries":[{"type":"minecraft:item","name":"#demo:note"}]}]}`,
	})
	output, err := runCommand(t, "build", dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	data := readArchive(t, filepath.Join(dir, "build", "data.zip"))

	recipe := decodeObject(t, data["data/demo/recipe/note.json"])
	ingredients := recipe["ingredients"].([]any)
	ingredient := ingredients[0].(map[string]any)
	if ingredient["fabric:type"] != "fabric:custom_data" {
		t.Fatalf("unexpected ingredient %v", ingredient)
	}
	result := recipe["result"].(map[string]any)
	if result["id"] != "minecraft:paper" {
		t.Fatalf("unexpected result %v", result)
	}
	components := result["components"].(map[string]any)
	customData := components["minecraft:custom_data"].(map[string]any)
	if customData["storyteller:item"] != "demo:note" {
		t.Fatalf("unexpected marker %v", customData)
	}

	loot := decodeObject(t, data["data/demo/loot_table/chest.json"])
	pools := loot["pools"].([]any)
	entries := pools[0].(map[string]any)["entries"].([]any)
	entry := entries[0].(map[string]any)
	if entry["name"] != "minecraft:paper" {
		t.Fatalf("unexpected loot name %v", entry["name"])
	}
	modifier := entry["modifier"].([]any)[0].(map[string]any)
	if modifier["type"] != "minecraft:set_components" {
		t.Fatalf("unexpected modifier %v", modifier)
	}

	source, err := os.ReadFile(filepath.Join(dir, "data", "demo", "recipe", "note.json"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(source), "#demo:note") {
		t.Fatalf("source file was modified: %s", source)
	}
}

func TestBuildRewritesDeployedData(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/item/note.json":    itemRewriteItem,
		"data/demo/recipe/note.json":  `{"type":"minecraft:crafting_shapeless","ingredients":["#demo:note"],"result":"minecraft:book"}`,
	})
	minecraft := t.TempDir()
	worldDir := filepath.Join(minecraft, "saves", "Test World")
	if err := os.MkdirAll(worldDir, 0o755); err != nil {
		t.Fatal(err)
	}
	output, err := runCommand(t, "build", "--world", worldDir, dir)
	if err != nil {
		t.Fatalf("build failed: %v (%s)", err, output)
	}
	target := filepath.Join(worldDir, "datapacks", filepath.Base(dir), "data", "demo", "recipe", "note.json")
	content, err := os.ReadFile(target)
	if err != nil {
		t.Fatal(err)
	}
	recipe := decodeObject(t, string(content))
	ingredient := recipe["ingredients"].([]any)[0].(map[string]any)
	if ingredient["fabric:type"] != "fabric:custom_data" {
		t.Fatalf("unexpected ingredient %v", ingredient)
	}
}

func TestBuildRejectsUnknownResultReference(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/item/note.json":    itemRewriteItem,
		"data/demo/recipe/note.json":  `{"type":"minecraft:crafting_shapeless","ingredients":["minecraft:paper"],"result":"#demo:missing"}`,
	})
	output, err := runCommand(t, "build", dir)
	if err == nil {
		t.Fatalf("expected build to fail (%s)", output)
	}
	if !strings.Contains(err.Error(), "demo/recipe/note.json") {
		t.Fatalf("unexpected error %q", err)
	}
	if _, statErr := os.Stat(filepath.Join(dir, "build", "data.zip")); !os.IsNotExist(statErr) {
		t.Fatalf("data archive should not exist: %v", statErr)
	}
}

func TestBuildRejectsMalformedRecipeJSON(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                  validPackMetadata,
		"assets/demo/lang/en_us.json":  "{}\n",
		"data/demo/recipe/broken.json": "{",
	})
	output, err := runCommand(t, "build", dir)
	if err == nil {
		t.Fatalf("expected build to fail (%s)", output)
	}
	if !strings.Contains(err.Error(), "demo/recipe/broken.json") {
		t.Fatalf("unexpected error %q", err)
	}
}

func TestBuildRejectsInvalidItemDefinition(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                 validPackMetadata,
		"assets/demo/lang/en_us.json": "{}\n",
		"data/demo/item/note.json":    `{"base":"minecraft:paper"}`,
	})
	output, err := runCommand(t, "build", dir)
	if err == nil {
		t.Fatalf("expected build to fail (%s)", output)
	}
	if !strings.Contains(err.Error(), "demo/item/note.json") {
		t.Fatalf("unexpected error %q", err)
	}
}
