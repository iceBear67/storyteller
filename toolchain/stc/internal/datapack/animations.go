package datapack

import (
	"bytes"
	"encoding/json"
	"fmt"
	"strings"
)

// ExportAnimations preserves the server timeline and converts Bedrock event lists
// to the single instruction string GeckoLib reads for each client keyframe.
func ExportAnimations(data, assets *Pack) error {
	assetIDs := make(map[string]string)
	animationID := func(path string) string {
		name := strings.TrimSuffix(path, ".json")
		return strings.TrimSuffix(strings.TrimSuffix(name, ".animations"), ".animation")
	}
	for _, asset := range assets.Paths() {
		_, relative, ok := strings.Cut(asset, "/")
		if ok && strings.HasPrefix(relative, "geckolib/animations/") && strings.HasSuffix(asset, ".json") {
			assetIDs[animationID(asset)] = asset
		}
	}
	for _, source := range data.Paths() {
		namespace, relative, ok := strings.Cut(source, "/")
		name, animation := strings.CutPrefix(relative, "animation/")
		if !ok || !animation || !strings.HasSuffix(name, ".json") {
			continue
		}
		target := namespace + "/geckolib/animations/" + name
		id := animationID(target)
		if previous, exists := assetIDs[id]; exists {
			return fmt.Errorf("animation %s conflicts with %s", source, previous)
		}
		assetIDs[id] = source
		content, err := data.Read(source)
		if err != nil {
			return err
		}
		decoder := json.NewDecoder(bytes.NewReader(content))
		decoder.UseNumber()
		var file map[string]any
		if !json.Valid(content) {
			return fmt.Errorf("invalid animation JSON in %s", source)
		}
		if err := decoder.Decode(&file); err != nil {
			return fmt.Errorf("%s: %w", source, err)
		}
		clips, ok := file["animations"].(map[string]any)
		if !ok {
			return fmt.Errorf("missing animations object in %s", source)
		}
		changed := false
		for clipName, value := range clips {
			clip, ok := value.(map[string]any)
			if !ok {
				return fmt.Errorf("invalid clip %s in %s", clipName, source)
			}
			if _, exists := clip["timeline"]; !exists {
				continue
			}
			timeline, ok := clip["timeline"].(map[string]any)
			if !ok {
				return fmt.Errorf("invalid timeline in %s, clip %s", source, clipName)
			}
			for timestamp, entry := range timeline {
				if _, ok := entry.(string); ok {
					continue
				}
				list, ok := entry.([]any)
				if !ok {
					return fmt.Errorf("invalid instruction at %s in %s, clip %s", timestamp, source, clipName)
				}
				lines := make([]string, len(list))
				for i, item := range list {
					line, ok := item.(string)
					if !ok {
						return fmt.Errorf("invalid instruction at %s[%d] in %s, clip %s", timestamp, i, source, clipName)
					}
					lines[i] = line
				}
				timeline[timestamp] = strings.Join(lines, "\n")
				changed = true
			}
		}
		if changed {
			content, err = json.Marshal(file)
			if err != nil {
				return fmt.Errorf("%s: %w", source, err)
			}
		}
		if err := assets.Write(target, content); err != nil {
			return err
		}
	}
	return nil
}
