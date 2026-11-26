package workspace

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
)

type Pack struct {
	Description  json.RawMessage            `json:"description"`
	Resourcepack map[string]json.RawMessage `json:"resourcepack"`
	Datapack     map[string]json.RawMessage `json:"datapack"`
}

type Workspace struct {
	Root     string
	Pack     Pack
	Features map[string]json.RawMessage
	Filter   map[string]json.RawMessage
	Overlays map[string]json.RawMessage
	Language map[string]json.RawMessage
	Config   Config
}

type packFile struct {
	Pack     Pack                       `json:"pack"`
	Features map[string]json.RawMessage `json:"features"`
	Filter   map[string]json.RawMessage `json:"filter"`
	Overlays map[string]json.RawMessage `json:"overlays"`
	Language map[string]json.RawMessage `json:"language"`
}

func Open(dir string) (*Workspace, error) {
	info, err := os.Stat(dir)
	if err != nil {
		return nil, err
	}
	if !info.IsDir() {
		return nil, fmt.Errorf("%s is not a directory", dir)
	}
	content, err := os.ReadFile(filepath.Join(dir, "pack.json"))
	if err != nil {
		return nil, err
	}
	var file packFile
	if err := json.Unmarshal(content, &file); err != nil {
		return nil, fmt.Errorf("read pack.json: %w", err)
	}
	if len(file.Pack.Description) == 0 || string(file.Pack.Description) == "null" {
		return nil, errors.New("pack.json: pack.description is required")
	}
	if len(file.Pack.Resourcepack) == 0 {
		return nil, errors.New("pack.json: pack.resourcepack is required")
	}
	if len(file.Pack.Datapack) == 0 {
		return nil, errors.New("pack.json: pack.datapack is required")
	}
	config, err := LoadConfig(dir)
	if err != nil {
		return nil, err
	}
	return &Workspace{
		Root:     dir,
		Pack:     file.Pack,
		Features: file.Features,
		Filter:   file.Filter,
		Overlays: file.Overlays,
		Language: file.Language,
		Config:   config,
	}, nil
}
