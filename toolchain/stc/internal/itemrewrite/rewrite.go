package itemrewrite

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"strings"
)

func decodeJSON(name string, content []byte) (any, error) {
	decoder := json.NewDecoder(bytes.NewReader(content))
	decoder.UseNumber()
	var value any
	if err := decoder.Decode(&value); err != nil {
		return nil, fmt.Errorf("%s: %w", name, err)
	}
	var extra any
	if err := decoder.Decode(&extra); err != io.EOF {
		if err == nil {
			return nil, fmt.Errorf("%s: unexpected trailing JSON value", name)
		}
		return nil, fmt.Errorf("%s: %w", name, err)
	}
	return value, nil
}

func encodeJSON(value any) ([]byte, error) {
	var buffer bytes.Buffer
	encoder := json.NewEncoder(&buffer)
	encoder.SetEscapeHTML(false)
	encoder.SetIndent("", "  ")
	if err := encoder.Encode(value); err != nil {
		return nil, err
	}
	return buffer.Bytes(), nil
}

func (p *Pass) rewriteRecipe(name string, content []byte) ([]byte, bool, error) {
	decoded, err := decodeJSON(name, content)
	if err != nil {
		return nil, false, err
	}
	root, ok := decoded.(map[string]any)
	if !ok {
		return nil, false, fmt.Errorf("%s: recipe must be a JSON object", name)
	}
	changed, err := p.rewriteRecipeFields(root, name)
	if err != nil {
		return nil, false, err
	}
	if err := p.checkRemaining(root, name); err != nil {
		return nil, false, err
	}
	if !changed {
		return content, false, nil
	}
	encoded, err := encodeJSON(root)
	if err != nil {
		return nil, false, fmt.Errorf("%s: %w", name, err)
	}
	return encoded, true, nil
}

func (p *Pass) rewriteRecipeFields(root map[string]any, name string) (bool, error) {
	recipeType, ok := root["type"].(string)
	if !ok {
		return false, fmt.Errorf("%s.type: must be a string", name)
	}
	changed := false
	if recipeType == "minecraft:brewing" {
		for _, key := range []string{"input", "reagent"} {
			value, exists := root[key]
			if !exists {
				continue
			}
			potion, ok := value.(map[string]any)
			if !ok {
				return false, fmt.Errorf("%s.%s: potion ingredient must be an object", name, key)
			}
			current, err := p.rewriteField(potion, "item", name+"."+key)
			if err != nil {
				return false, err
			}
			changed = changed || current
		}
		return p.rewriteResultField(root, "output", name, changed)
	}

	var singles []string
	var lists []string
	var maps []string
	switch recipeType {
	case "minecraft:crafting_shaped":
		maps = []string{"key"}
	case "minecraft:crafting_shapeless":
		lists = []string{"ingredients"}
	case "minecraft:crafting_transmute":
		singles = []string{"input", "material"}
	case "minecraft:smelting", "minecraft:blasting", "minecraft:smoking", "minecraft:campfire_cooking", "minecraft:stonecutting":
		singles = []string{"ingredient"}
	case "minecraft:smithing_transform", "minecraft:smithing_trim":
		singles = []string{"template", "base", "addition"}
	default:
		singles = []string{"ingredient", "template", "base", "addition", "input", "material"}
		lists = []string{"ingredients"}
		maps = []string{"key"}
	}
	for _, key := range singles {
		current, err := p.rewriteField(root, key, name+"."+key)
		if err != nil {
			return false, err
		}
		changed = changed || current
	}
	for _, key := range lists {
		current, err := p.rewriteListField(root, key, name+"."+key)
		if err != nil {
			return false, err
		}
		changed = changed || current
	}
	for _, key := range maps {
		current, err := p.rewriteMapField(root, key, name+"."+key)
		if err != nil {
			return false, err
		}
		changed = changed || current
	}
	return p.rewriteResultField(root, "result", name, changed)
}

func (p *Pass) rewriteField(object map[string]any, key, where string) (bool, error) {
	value, ok := object[key]
	if !ok {
		return false, nil
	}
	rewritten, changed, err := p.rewriteIngredient(value, where)
	if err != nil {
		return false, err
	}
	if changed {
		object[key] = rewritten
	}
	return changed, nil
}

func (p *Pass) rewriteListField(object map[string]any, key, where string) (bool, error) {
	value, ok := object[key]
	if !ok {
		return false, nil
	}
	rewritten, changed, err := p.rewriteIngredientList(value, where)
	if err != nil {
		return false, err
	}
	if changed {
		object[key] = rewritten
	}
	return changed, nil
}

func (p *Pass) rewriteMapField(object map[string]any, key, where string) (bool, error) {
	value, ok := object[key]
	if !ok {
		return false, nil
	}
	rewritten, changed, err := p.rewriteIngredientMap(value, where)
	if err != nil {
		return false, err
	}
	if changed {
		object[key] = rewritten
	}
	return changed, nil
}

func (p *Pass) rewriteResultField(object map[string]any, key, name string, changed bool) (bool, error) {
	value, ok := object[key]
	if !ok {
		return changed, nil
	}
	rewritten, resultChanged, err := p.expandResult(value, name+"."+key)
	if err != nil {
		return false, err
	}
	if resultChanged {
		object[key] = rewritten
	}
	return changed || resultChanged, nil
}

func (p *Pass) rewriteIngredient(value any, where string) (any, bool, error) {
	switch current := value.(type) {
	case string:
		if !strings.HasPrefix(current, "#") {
			return current, false, nil
		}
		def, ok := p.definitions[strings.TrimPrefix(current, "#")]
		if !ok {
			return current, false, nil
		}
		return customDataIngredient(def), true, nil
	case []any:
		rewritten := make([]any, len(current))
		changed := false
		for i, element := range current {
			text, ok := element.(string)
			if !ok {
				return nil, false, fmt.Errorf("%s[%d]: ingredient alternative must be a string", where, i)
			}
			if !strings.HasPrefix(text, "#") {
				rewritten[i] = text
				continue
			}
			def, found := p.definitions[strings.TrimPrefix(text, "#")]
			if !found {
				rewritten[i] = text
				continue
			}
			rewritten[i] = customDataIngredient(def)
			changed = true
		}
		if !changed {
			return current, false, nil
		}
		return map[string]any{
			"fabric:type": "fabric:any",
			"ingredients": rewritten,
		}, true, nil
	case map[string]any:
		return p.rewriteCustomIngredient(current, where)
	default:
		return nil, false, fmt.Errorf("%s: ingredient must be a string, array, or object", where)
	}
}

func (p *Pass) rewriteIngredientList(value any, where string) (any, bool, error) {
	list, ok := value.([]any)
	if !ok {
		return nil, false, fmt.Errorf("%s: ingredients must be an array", where)
	}
	changed := false
	for i, element := range list {
		rewritten, current, err := p.rewriteIngredient(element, fmt.Sprintf("%s[%d]", where, i))
		if err != nil {
			return nil, false, err
		}
		if current {
			list[i] = rewritten
			changed = true
		}
	}
	return list, changed, nil
}

func (p *Pass) rewriteIngredientMap(value any, where string) (any, bool, error) {
	object, ok := value.(map[string]any)
	if !ok {
		return nil, false, fmt.Errorf("%s: key must be an object", where)
	}
	changed := false
	for symbol, element := range object {
		rewritten, current, err := p.rewriteIngredient(element, where+"."+symbol)
		if err != nil {
			return nil, false, err
		}
		if current {
			object[symbol] = rewritten
			changed = true
		}
	}
	return object, changed, nil
}

func (p *Pass) rewriteCustomIngredient(object map[string]any, where string) (any, bool, error) {
	typeName, ok := object["fabric:type"].(string)
	if !ok {
		return nil, false, fmt.Errorf("%s: ingredient object must have a string fabric:type", where)
	}
	switch typeName {
	case "fabric:any", "fabric:all":
		value, ok := object["ingredients"]
		if !ok {
			return object, false, nil
		}
		rewritten, changed, err := p.rewriteIngredientList(value, where+".ingredients")
		if err != nil {
			return nil, false, err
		}
		if changed {
			object["ingredients"] = rewritten
		}
		return object, changed, nil
	case "fabric:difference":
		changed := false
		for _, key := range []string{"base", "subtracted"} {
			current, err := p.rewriteField(object, key, where+"."+key)
			if err != nil {
				return nil, false, err
			}
			changed = changed || current
		}
		return object, changed, nil
	case "fabric:components", "fabric:custom_data":
		changed, err := p.rewriteField(object, "base", where+".base")
		if err != nil {
			return nil, false, err
		}
		return object, changed, nil
	default:
		if err := p.checkRemaining(object, where); err != nil {
			return nil, false, err
		}
		return object, false, nil
	}
}

func customDataIngredient(def definition) map[string]any {
	return map[string]any{
		"fabric:type": "fabric:custom_data",
		"base":        def.base,
		"nbt": map[string]any{
			definitionKey: def.id,
		},
	}
}

func (p *Pass) expandResult(value any, where string) (any, bool, error) {
	switch current := value.(type) {
	case string:
		if !strings.HasPrefix(current, "#") {
			return current, false, nil
		}
		def, ok := p.definitions[strings.TrimPrefix(current, "#")]
		if !ok {
			return nil, false, fmt.Errorf("%s: unknown item definition %q", where, current)
		}
		components, err := p.componentPatch(def, nil, where)
		if err != nil {
			return nil, false, err
		}
		return map[string]any{"id": def.base, "components": components}, true, nil
	case map[string]any:
		rawID, exists := current["id"]
		if !exists {
			return current, false, nil
		}
		id, ok := rawID.(string)
		if !ok {
			return nil, false, fmt.Errorf("%s.id: must be a string", where)
		}
		if !strings.HasPrefix(id, "#") {
			return current, false, nil
		}
		def, ok := p.definitions[strings.TrimPrefix(id, "#")]
		if !ok {
			return nil, false, fmt.Errorf("%s.id: unknown item definition %q", where, id)
		}
		components, err := p.componentPatch(def, current["components"], where)
		if err != nil {
			return nil, false, err
		}
		result := make(map[string]any, len(current))
		for key, element := range current {
			result[key] = element
		}
		result["id"] = def.base
		result["components"] = components
		return result, true, nil
	default:
		return nil, false, fmt.Errorf("%s: must be an item ID string or an object", where)
	}
}

func (p *Pass) componentPatch(def definition, overrides any, where string) (map[string]any, error) {
	merged := make(map[string]patchEntry, len(def.components)+2)
	for id, entry := range def.components {
		merged[id] = entry
	}
	if overrides != nil {
		parsed, err := parseComponents(overrides, where)
		if err != nil {
			return nil, err
		}
		for id, entry := range parsed {
			merged[id] = entry
		}
	}
	customData := make(map[string]any)
	if entry, ok := merged["minecraft:custom_data"]; ok && !entry.removed {
		existing, ok := entry.value.(map[string]any)
		if !ok {
			return nil, fmt.Errorf("%s.components.minecraft:custom_data: must be an object", where)
		}
		for key, element := range existing {
			customData[key] = element
		}
	}
	delete(merged, "minecraft:custom_data")
	customData[definitionKey] = def.id
	merged["minecraft:custom_data"] = patchEntry{value: customData}
	merged["minecraft:item_model"] = patchEntry{value: def.model}
	result := make(map[string]any, len(merged))
	for id, entry := range merged {
		if entry.removed {
			result["!"+id] = map[string]any{}
			continue
		}
		result[id] = entry.value
	}
	return result, nil
}

func (p *Pass) rewriteLootTable(name string, content []byte) ([]byte, bool, error) {
	decoded, err := decodeJSON(name, content)
	if err != nil {
		return nil, false, err
	}
	root, ok := decoded.(map[string]any)
	if !ok {
		return nil, false, fmt.Errorf("%s: loot table must be a JSON object", name)
	}
	changed := false
	if poolsValue, ok := root["pools"]; ok {
		pools, ok := poolsValue.([]any)
		if !ok {
			return nil, false, fmt.Errorf("%s.pools: must be an array", name)
		}
		for i, poolValue := range pools {
			poolWhere := fmt.Sprintf("%s.pools[%d]", name, i)
			pool, ok := poolValue.(map[string]any)
			if !ok {
				return nil, false, fmt.Errorf("%s: must be an object", poolWhere)
			}
			entriesValue, ok := pool["entries"]
			if !ok {
				continue
			}
			entries, ok := entriesValue.([]any)
			if !ok {
				return nil, false, fmt.Errorf("%s.entries: must be an array", poolWhere)
			}
			for j, entryValue := range entries {
				entryWhere := fmt.Sprintf("%s.entries[%d]", poolWhere, j)
				entry, ok := entryValue.(map[string]any)
				if !ok {
					return nil, false, fmt.Errorf("%s: must be an object", entryWhere)
				}
				current, err := p.rewriteLootEntry(entry, entryWhere)
				if err != nil {
					return nil, false, err
				}
				changed = changed || current
			}
		}
	}
	if err := p.checkRemaining(root, name); err != nil {
		return nil, false, err
	}
	if !changed {
		return content, false, nil
	}
	encoded, err := encodeJSON(root)
	if err != nil {
		return nil, false, fmt.Errorf("%s: %w", name, err)
	}
	return encoded, true, nil
}

func (p *Pass) rewriteLootEntry(entry map[string]any, where string) (bool, error) {
	changed := false
	entryType, _ := entry["type"].(string)
	switch entryType {
	case "minecraft:item":
		name, ok := entry["name"].(string)
		if !ok {
			return false, fmt.Errorf("%s.name: must be a string", where)
		}
		if strings.HasPrefix(name, "#") {
			def, ok := p.definitions[strings.TrimPrefix(name, "#")]
			if !ok {
				return false, fmt.Errorf("%s.name: unknown item definition %q", where, name)
			}
			entry["name"] = def.base
			if err := p.prependModifier(entry, def, where); err != nil {
				return false, err
			}
			changed = true
		}
	case "minecraft:tag":
		items, ok := entry["items"]
		if !ok {
			return false, fmt.Errorf("%s.items: is required", where)
		}
		switch current := items.(type) {
		case string:
			if strings.HasPrefix(current, "#") {
				def, ok := p.definitions[strings.TrimPrefix(current, "#")]
				if ok {
					delete(entry, "items")
					delete(entry, "expand")
					entry["type"] = "minecraft:item"
					entry["name"] = def.base
					if err := p.prependModifier(entry, def, where); err != nil {
						return false, err
					}
					changed = true
				}
			}
		case []any:
			for i, element := range current {
				text, ok := element.(string)
				if !ok {
					return false, fmt.Errorf("%s.items[%d]: must be a string", where, i)
				}
				if strings.HasPrefix(text, "#") {
					if _, ok := p.definitions[strings.TrimPrefix(text, "#")]; ok {
						return false, fmt.Errorf("%s.items[%d]: item definition %q cannot be used in a tag item list", where, i, text)
					}
				}
			}
		default:
			return false, fmt.Errorf("%s.items: must be a string or an array", where)
		}
	}
	if childrenValue, ok := entry["children"]; ok {
		children, ok := childrenValue.([]any)
		if !ok {
			return false, fmt.Errorf("%s.children: must be an array", where)
		}
		for i, childValue := range children {
			child, ok := childValue.(map[string]any)
			if !ok {
				return false, fmt.Errorf("%s.children[%d]: must be an object", where, i)
			}
			childChanged, err := p.rewriteLootEntry(child, fmt.Sprintf("%s.children[%d]", where, i))
			if err != nil {
				return false, err
			}
			changed = changed || childChanged
		}
	}
	if err := p.checkModifier(entry, where); err != nil {
		return false, err
	}
	return changed, nil
}

func (p *Pass) prependModifier(entry map[string]any, def definition, where string) error {
	components, err := p.componentPatch(def, nil, where)
	if err != nil {
		return err
	}
	function := map[string]any{
		"type":       "minecraft:set_components",
		"components": components,
	}
	value, ok := entry["modifier"]
	if !ok {
		entry["modifier"] = []any{function}
		return nil
	}
	switch current := value.(type) {
	case []any:
		entry["modifier"] = append([]any{function}, current...)
	case map[string]any, string:
		entry["modifier"] = []any{function, current}
	default:
		return fmt.Errorf("%s.modifier: must be an object, string, or array", where)
	}
	return nil
}

func (p *Pass) checkModifier(value any, where string) error {
	switch current := value.(type) {
	case map[string]any:
		if current["type"] == "minecraft:set_item" {
			if item, ok := current["item"].(string); ok && strings.HasPrefix(item, "#") {
				return fmt.Errorf("%s.item: item definitions cannot be used with minecraft:set_item", where)
			}
		}
		for key, element := range current {
			if err := p.checkModifier(element, where+"."+key); err != nil {
				return err
			}
		}
	case []any:
		for i, element := range current {
			if err := p.checkModifier(element, fmt.Sprintf("%s[%d]", where, i)); err != nil {
				return err
			}
		}
	}
	return nil
}

func (p *Pass) checkRemaining(value any, where string) error {
	switch current := value.(type) {
	case string:
		if strings.HasPrefix(current, "#") {
			if _, ok := p.definitions[strings.TrimPrefix(current, "#")]; ok {
				return fmt.Errorf("%s: item definition %q appears in an unsupported position", where, current)
			}
		}
	case []any:
		for i, element := range current {
			if err := p.checkRemaining(element, fmt.Sprintf("%s[%d]", where, i)); err != nil {
				return err
			}
		}
	case map[string]any:
		for key, element := range current {
			if key == "components" || key == "nbt" || key == "pattern" {
				continue
			}
			if err := p.checkRemaining(element, where+"."+key); err != nil {
				return err
			}
		}
	}
	return nil
}
