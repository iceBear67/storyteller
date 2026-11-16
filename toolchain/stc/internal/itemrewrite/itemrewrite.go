package itemrewrite

import (
	"fmt"
	"regexp"
	"strings"

	"io.ib67.mods.storyteller/toolchain/internal/datapack"
)

const definitionKey = "storyteller:item"

var identifierPattern = regexp.MustCompile(`^[a-z0-9_.-]+:[a-z0-9/._-]+$`)

type Pass struct {
	definitions map[string]definition
}

type definition struct {
	id         string
	base       string
	model      string
	components map[string]patchEntry
}

type patchEntry struct {
	removed bool
	value   any
}

func New() *Pass {
	return &Pass{}
}

func (p *Pass) Name() string {
	return "itemrewrite"
}

func (p *Pass) Apply(pack *datapack.Pack) error {
	p.definitions = make(map[string]definition)
	for _, name := range pack.Paths() {
		id, ok := itemDefinitionID(name)
		if !ok {
			continue
		}
		content, err := pack.Read(name)
		if err != nil {
			return err
		}
		parsed, err := parseDefinition(id, content, name)
		if err != nil {
			return err
		}
		if _, exists := p.definitions[id]; exists {
			return fmt.Errorf("%s: duplicate item definition %q", name, id)
		}
		p.definitions[id] = parsed
	}
	for _, name := range pack.Paths() {
		switch {
		case isDataFile(name, "recipe"):
			content, err := pack.Read(name)
			if err != nil {
				return err
			}
			rewritten, changed, err := p.rewriteRecipe(name, content)
			if err != nil {
				return err
			}
			if changed {
				if err := pack.Write(name, rewritten); err != nil {
					return err
				}
			}
		case isDataFile(name, "loot_table"):
			content, err := pack.Read(name)
			if err != nil {
				return err
			}
			rewritten, changed, err := p.rewriteLootTable(name, content)
			if err != nil {
				return err
			}
			if changed {
				if err := pack.Write(name, rewritten); err != nil {
					return err
				}
			}
		}
	}
	return nil
}

func itemDefinitionID(name string) (string, bool) {
	parts := strings.Split(name, "/")
	if len(parts) < 3 || parts[1] != "item" || !strings.HasSuffix(name, ".json") {
		return "", false
	}
	return parts[0] + ":" + strings.TrimSuffix(strings.Join(parts[2:], "/"), ".json"), true
}

func isDataFile(name, directory string) bool {
	parts := strings.Split(name, "/")
	return len(parts) >= 3 && parts[1] == directory && strings.HasSuffix(name, ".json")
}

func parseDefinition(id string, content []byte, name string) (definition, error) {
	decoded, err := decodeJSON(name, content)
	if err != nil {
		return definition{}, err
	}
	object, ok := decoded.(map[string]any)
	if !ok {
		return definition{}, fmt.Errorf("%s: item definition must be a JSON object", name)
	}
	for key := range object {
		switch key {
		case "base", "model", "components":
		default:
			return definition{}, fmt.Errorf("%s: unknown field %q", name, key)
		}
	}
	base, err := requiredIdentifier(object, "base", name)
	if err != nil {
		return definition{}, err
	}
	if base == "minecraft:air" {
		return definition{}, fmt.Errorf("%s.base: must not be minecraft:air", name)
	}
	model, err := requiredIdentifier(object, "model", name)
	if err != nil {
		return definition{}, err
	}
	components, err := parseComponents(object["components"], name)
	if err != nil {
		return definition{}, err
	}
	return definition{id: id, base: base, model: model, components: components}, nil
}

func requiredIdentifier(object map[string]any, key, name string) (string, error) {
	value, ok := object[key]
	if !ok {
		return "", fmt.Errorf("%s.%s: is required", name, key)
	}
	text, ok := value.(string)
	if !ok {
		return "", fmt.Errorf("%s.%s: must be a string", name, key)
	}
	if !identifierPattern.MatchString(text) {
		return "", fmt.Errorf("%s.%s: %q is not a valid identifier", name, key, text)
	}
	return text, nil
}

func parseComponents(value any, name string) (map[string]patchEntry, error) {
	components := make(map[string]patchEntry)
	if value == nil {
		return components, nil
	}
	object, ok := value.(map[string]any)
	if !ok {
		return nil, fmt.Errorf("%s.components: must be an object", name)
	}
	for key, element := range object {
		removed := strings.HasPrefix(key, "!")
		componentID := key
		if removed {
			componentID = strings.TrimPrefix(key, "!")
		}
		if !identifierPattern.MatchString(componentID) {
			return nil, fmt.Errorf("%s.components: %q is not a valid component ID", name, key)
		}
		if componentID == "minecraft:item_model" {
			return nil, fmt.Errorf("%s.components: use the model field instead of the item_model component", name)
		}
		if _, exists := components[componentID]; exists {
			return nil, fmt.Errorf("%s.components: component %q is both set and removed", name, componentID)
		}
		if removed {
			empty, ok := element.(map[string]any)
			if !ok || len(empty) != 0 {
				return nil, fmt.Errorf("%s.components.%s: removal value must be an empty object", name, key)
			}
			components[componentID] = patchEntry{removed: true}
			continue
		}
		if componentID == "minecraft:custom_data" {
			if _, ok := element.(map[string]any); !ok {
				return nil, fmt.Errorf("%s.components.%s: must be an object", name, componentID)
			}
		}
		components[componentID] = patchEntry{value: element}
	}
	return components, nil
}
