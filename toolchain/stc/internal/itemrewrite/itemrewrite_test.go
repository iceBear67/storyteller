package itemrewrite

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"io.ib67.mods.storyteller/toolchain/internal/datapack"
)

const noteDefinition = `{
  "base": "minecraft:paper",
  "model": "demo:note",
  "components": {
    "minecraft:item_name": {"text": "Quest & Note"},
    "minecraft:custom_data": {"quest": "note"}
  }
}`

func createPack(t *testing.T, files map[string]string) *datapack.Pack {
	t.Helper()
	dir := t.TempDir()
	for name, content := range files {
		target := filepath.Join(dir, filepath.FromSlash(name))
		if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(target, []byte(content), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	pack, err := datapack.Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	return pack
}

func applyPass(t *testing.T, files map[string]string) (*datapack.Pack, error) {
	t.Helper()
	pack := createPack(t, files)
	return pack, New().Apply(pack)
}

func readObject(t *testing.T, pack *datapack.Pack, name string) map[string]any {
	t.Helper()
	content, err := pack.Read(name)
	if err != nil {
		t.Fatal(err)
	}
	var value any
	if err := json.Unmarshal(content, &value); err != nil {
		t.Fatal(err)
	}
	return asObject(t, value)
}

func asObject(t *testing.T, value any) map[string]any {
	t.Helper()
	object, ok := value.(map[string]any)
	if !ok {
		t.Fatalf("expected an object, got %T", value)
	}
	return object
}

func asArray(t *testing.T, value any) []any {
	t.Helper()
	list, ok := value.([]any)
	if !ok {
		t.Fatalf("expected an array, got %T", value)
	}
	return list
}

func asString(t *testing.T, value any) string {
	t.Helper()
	text, ok := value.(string)
	if !ok {
		t.Fatalf("expected a string, got %T", value)
	}
	return text
}

func asNumber(t *testing.T, value any) float64 {
	t.Helper()
	number, ok := value.(float64)
	if !ok {
		t.Fatalf("expected a number, got %T", value)
	}
	return number
}

func assertCustomDataIngredient(t *testing.T, value any, id string) {
	t.Helper()
	ingredient := asObject(t, value)
	if asString(t, ingredient["fabric:type"]) != "fabric:custom_data" {
		t.Fatalf("unexpected fabric type %v", ingredient["fabric:type"])
	}
	if asString(t, ingredient["base"]) != "minecraft:paper" {
		t.Fatalf("unexpected base %v", ingredient["base"])
	}
	nbt := asObject(t, ingredient["nbt"])
	if asString(t, nbt["storyteller:item"]) != id {
		t.Fatalf("unexpected marker %v", nbt["storyteller:item"])
	}
}

func TestRecipeIngredientRewrite(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["#demo:note", "minecraft:ink_sac"],
  "result": "minecraft:book"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	ingredients := asArray(t, recipe["ingredients"])
	assertCustomDataIngredient(t, ingredients[0], "demo:note")
	if asString(t, ingredients[1]) != "minecraft:ink_sac" {
		t.Fatalf("unexpected second ingredient %v", ingredients[1])
	}
}

func TestUnknownTagIsPreserved(t *testing.T) {
	original := `{"type":"minecraft:crafting_shapeless","ingredients":["#minecraft:planks"],"result":"minecraft:stick"}`
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json":    noteDefinition,
		"demo/recipe/stick.json": original,
	})
	if err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/recipe/stick.json")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != original {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestAlternativeArrayRewrite(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/shaped.json": `{
  "type": "minecraft:crafting_shaped",
  "pattern": ["A#", "#A"],
  "key": {"A": ["#demo:note", "minecraft:paper"], "#": "minecraft:stick"},
  "result": "minecraft:book"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/shaped.json")
	key := asObject(t, recipe["key"])
	alternative := asObject(t, key["A"])
	if asString(t, alternative["fabric:type"]) != "fabric:any" {
		t.Fatalf("unexpected fabric type %v", alternative["fabric:type"])
	}
	ingredients := asArray(t, alternative["ingredients"])
	assertCustomDataIngredient(t, ingredients[0], "demo:note")
	if asString(t, ingredients[1]) != "minecraft:paper" {
		t.Fatalf("unexpected second ingredient %v", ingredients[1])
	}
	pattern := asArray(t, recipe["pattern"])
	if asString(t, pattern[0]) != "A#" || asString(t, pattern[1]) != "#A" {
		t.Fatalf("unexpected pattern %v", pattern)
	}
}

func TestComponentTextIsUntouched(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["#demo:note"],
  "result": {
    "id": "minecraft:book",
    "components": {"minecraft:item_name": {"text": "#demo:note"}}
  }
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	result := asObject(t, recipe["result"])
	components := asObject(t, result["components"])
	itemName := asObject(t, components["minecraft:item_name"])
	if asString(t, itemName["text"]) != "#demo:note" {
		t.Fatalf("unexpected item name %v", itemName["text"])
	}
}

func TestResultStringExpansion(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper"],
  "result": "#demo:note"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	result := asObject(t, recipe["result"])
	if asString(t, result["id"]) != "minecraft:paper" {
		t.Fatalf("unexpected result id %v", result["id"])
	}
	components := asObject(t, result["components"])
	if asString(t, components["minecraft:item_model"]) != "demo:note" {
		t.Fatalf("unexpected item model %v", components["minecraft:item_model"])
	}
	customData := asObject(t, components["minecraft:custom_data"])
	if asString(t, customData["quest"]) != "note" {
		t.Fatalf("unexpected custom data %v", customData)
	}
	if asString(t, customData["storyteller:item"]) != "demo:note" {
		t.Fatalf("unexpected marker %v", customData["storyteller:item"])
	}
}

func TestResultObjectOverrides(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper"],
  "result": {
    "id": "#demo:note",
    "count": 2,
    "components": {"minecraft:rarity": "epic"}
  }
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	result := asObject(t, recipe["result"])
	if asNumber(t, result["count"]) != 2 {
		t.Fatalf("unexpected count %v", result["count"])
	}
	components := asObject(t, result["components"])
	if asString(t, components["minecraft:rarity"]) != "epic" {
		t.Fatalf("unexpected rarity %v", components["minecraft:rarity"])
	}
	if asString(t, components["minecraft:item_model"]) != "demo:note" {
		t.Fatalf("unexpected item model %v", components["minecraft:item_model"])
	}
}

func TestCustomDataRemoval(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": `{
  "base": "minecraft:paper",
  "model": "demo:note",
  "components": {"!minecraft:custom_data": {}}
}`,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper"],
  "result": "#demo:note"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	result := asObject(t, recipe["result"])
	components := asObject(t, result["components"])
	customData := asObject(t, components["minecraft:custom_data"])
	if len(customData) != 1 {
		t.Fatalf("unexpected custom data %v", customData)
	}
	if asString(t, customData["storyteller:item"]) != "demo:note" {
		t.Fatalf("unexpected marker %v", customData["storyteller:item"])
	}
}

func TestUnknownResultReference(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper"],
  "result": "#demo:missing"
}`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
	if !strings.Contains(err.Error(), "demo/recipe/note.json.result") || !strings.Contains(err.Error(), "#demo:missing") {
		t.Fatalf("unexpected error %q", err)
	}
}

func TestResultItemModelIsRejected(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper"],
  "result": {
    "id": "#demo:note",
    "components": {"minecraft:item_model": "demo:other"}
  }
}`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
}

func TestTransmuteKeepInputResultIsPreserved(t *testing.T) {
	original := `{"type":"minecraft:crafting_transmute","input":"minecraft:paper","material":"minecraft:gold_ingot","result":{"count":2}}`
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json":        noteDefinition,
		"demo/recipe/transmute.json": original,
	})
	if err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/recipe/transmute.json")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != original {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestFabricIngredientRecursion(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/any.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": [{"fabric:type": "fabric:any", "ingredients": ["#demo:note", "minecraft:paper"]}],
  "result": "minecraft:book"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/any.json")
	ingredients := asArray(t, recipe["ingredients"])
	anyIngredient := asObject(t, ingredients[0])
	nested := asArray(t, anyIngredient["ingredients"])
	assertCustomDataIngredient(t, nested[0], "demo:note")
}

func TestLootItemRewrite(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{
    "rolls": 1,
    "entries": [{
      "type": "minecraft:item",
      "name": "#demo:note",
      "weight": 3,
      "modifier": [{"type": "minecraft:set_count", "count": 2}]
    }]
  }]
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	loot := readObject(t, pack, "demo/loot_table/chest.json")
	pools := asArray(t, loot["pools"])
	entries := asArray(t, asObject(t, pools[0])["entries"])
	entry := asObject(t, entries[0])
	if asString(t, entry["name"]) != "minecraft:paper" {
		t.Fatalf("unexpected name %v", entry["name"])
	}
	if asNumber(t, entry["weight"]) != 3 {
		t.Fatalf("unexpected weight %v", entry["weight"])
	}
	modifiers := asArray(t, entry["modifier"])
	if len(modifiers) != 2 {
		t.Fatalf("unexpected modifiers %v", modifiers)
	}
	first := asObject(t, modifiers[0])
	if asString(t, first["type"]) != "minecraft:set_components" {
		t.Fatalf("unexpected first modifier %v", first["type"])
	}
	components := asObject(t, first["components"])
	customData := asObject(t, components["minecraft:custom_data"])
	if asString(t, customData["storyteller:item"]) != "demo:note" {
		t.Fatalf("unexpected marker %v", customData["storyteller:item"])
	}
	second := asObject(t, modifiers[1])
	if asString(t, second["type"]) != "minecraft:set_count" {
		t.Fatalf("unexpected second modifier %v", second["type"])
	}
}

func TestLootItemWithoutModifier(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{"type": "minecraft:item", "name": "#demo:note"}]}]
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	loot := readObject(t, pack, "demo/loot_table/chest.json")
	pools := asArray(t, loot["pools"])
	entries := asArray(t, asObject(t, pools[0])["entries"])
	entry := asObject(t, entries[0])
	modifiers := asArray(t, entry["modifier"])
	if len(modifiers) != 1 {
		t.Fatalf("unexpected modifiers %v", modifiers)
	}
}

func TestLootUnknownItemReference(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{"type": "minecraft:item", "name": "#demo:missing"}]}]
}`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
}

func TestLootTagConversion(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{"type": "minecraft:tag", "items": "#demo:note", "expand": true}]}]
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	loot := readObject(t, pack, "demo/loot_table/chest.json")
	pools := asArray(t, loot["pools"])
	entries := asArray(t, asObject(t, pools[0])["entries"])
	entry := asObject(t, entries[0])
	if asString(t, entry["type"]) != "minecraft:item" {
		t.Fatalf("unexpected type %v", entry["type"])
	}
	if asString(t, entry["name"]) != "minecraft:paper" {
		t.Fatalf("unexpected name %v", entry["name"])
	}
	if _, ok := entry["items"]; ok {
		t.Fatal("items field was not removed")
	}
	if _, ok := entry["expand"]; ok {
		t.Fatal("expand field was not removed")
	}
	modifiers := asArray(t, entry["modifier"])
	if len(modifiers) != 1 {
		t.Fatalf("unexpected modifiers %v", modifiers)
	}
}

func TestLootUnknownTagIsPreserved(t *testing.T) {
	original := `{"pools":[{"entries":[{"type":"minecraft:tag","items":"#minecraft:logs","expand":true}]}]}`
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json":        noteDefinition,
		"demo/loot_table/chest.json": original,
	})
	if err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/loot_table/chest.json")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != original {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestLootTagListRejectsDefinition(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{"type": "minecraft:tag", "items": ["#demo:note"]}]}]
}`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
}

func TestLootChildrenAreRewritten(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{
    "type": "minecraft:alternatives",
    "children": [{"type": "minecraft:item", "name": "#demo:note"}]
  }]}]
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	loot := readObject(t, pack, "demo/loot_table/chest.json")
	pools := asArray(t, loot["pools"])
	entries := asArray(t, asObject(t, pools[0])["entries"])
	children := asArray(t, asObject(t, entries[0])["children"])
	child := asObject(t, children[0])
	if asString(t, child["name"]) != "minecraft:paper" {
		t.Fatalf("unexpected name %v", child["name"])
	}
}

func TestLootSetItemIsRejected(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/loot_table/chest.json": `{
  "pools": [{"entries": [{
    "type": "minecraft:item",
    "name": "minecraft:paper",
    "modifier": {"type": "minecraft:set_item", "item": "#demo:note"}
  }]}]
}`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
}

func TestDefinitionValidation(t *testing.T) {
	cases := map[string]string{
		"unknown field":          `{"base":"minecraft:paper","model":"demo:note","extra":1}`,
		"missing base":           `{"model":"demo:note"}`,
		"missing model":          `{"base":"minecraft:paper"}`,
		"air base":               `{"base":"minecraft:air","model":"demo:note"}`,
		"invalid component":      `{"base":"minecraft:paper","model":"demo:note","components":{"Bad Key":{}}}`,
		"item model":             `{"base":"minecraft:paper","model":"demo:note","components":{"minecraft:item_model":"demo:note"}}`,
		"set and remove":         `{"base":"minecraft:paper","model":"demo:note","components":{"minecraft:rarity":"epic","!minecraft:rarity":{}}}`,
		"bad removal":            `{"base":"minecraft:paper","model":"demo:note","components":{"!minecraft:rarity":1}}`,
		"custom data not object": `{"base":"minecraft:paper","model":"demo:note","components":{"minecraft:custom_data":"x"}}`,
	}
	for name, content := range cases {
		t.Run(name, func(t *testing.T) {
			if _, err := applyPass(t, map[string]string{"demo/item/note.json": content}); err == nil {
				t.Fatal("expected an error")
			}
		})
	}
}

func TestNestedDefinitionID(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/nested/note.json": noteDefinition,
		"demo/recipe/note.json": `{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["#demo:nested/note"],
  "result": "minecraft:book"
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	recipe := readObject(t, pack, "demo/recipe/note.json")
	ingredients := asArray(t, recipe["ingredients"])
	assertCustomDataIngredient(t, ingredients[0], "demo:nested/note")
}

func TestFormattingPreservesHTMLCharacters(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json":   noteDefinition,
		"demo/recipe/note.json": `{"type":"minecraft:crafting_shapeless","ingredients":["#demo:note"],"result":"#demo:note"}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/recipe/note.json")
	if err != nil {
		t.Fatal(err)
	}
	text := string(content)
	if !strings.Contains(text, "Quest & Note") {
		t.Fatalf("unexpected escaped content %s", text)
	}
	if !strings.Contains(text, "\n  \"type\"") {
		t.Fatalf("unexpected indentation %s", text)
	}
}

func TestNumberLiteralsArePreserved(t *testing.T) {
	pack, err := applyPass(t, map[string]string{
		"demo/item/note.json": noteDefinition,
		"demo/recipe/smelt.json": `{
  "type": "minecraft:smelting",
  "ingredient": "#demo:note",
  "result": "minecraft:glass",
  "experience": 1.0,
  "cookingtime": 200
}`,
	})
	if err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/recipe/smelt.json")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(content), `"experience": 1.0`) {
		t.Fatalf("unexpected number formatting %s", content)
	}
}

func TestInvalidJSONReportsPath(t *testing.T) {
	_, err := applyPass(t, map[string]string{
		"demo/recipe/broken.json": `{`,
	})
	if err == nil {
		t.Fatal("expected an error")
	}
	if !strings.Contains(err.Error(), "demo/recipe/broken.json") {
		t.Fatalf("unexpected error %q", err)
	}
}
