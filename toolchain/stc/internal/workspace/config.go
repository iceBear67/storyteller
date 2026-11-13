package workspace

import (
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
)

const (
	buildWatchOutputWorldDirKey = "build.watch.outputWorldDir"
	packAssetsDirectoryKey      = "pack.assetsDirectory"
	packDataDirectoryKey        = "pack.dataDirectory"
)

type Config struct {
	Root                     string
	BuildWatchOutputWorldDir string
	AssetsDirectory          string
	DataDirectory            string
}

func LoadConfig(root string) (Config, error) {
	absoluteRoot, err := filepath.Abs(root)
	if err != nil {
		return Config{}, err
	}
	values := make(map[string]string)
	for _, name := range []string{"stc.json", filepath.Join(".stc", "overrides.json")} {
		entries, err := readConfigValues(filepath.Join(absoluteRoot, name))
		if err != nil {
			return Config{}, err
		}
		for key, value := range entries {
			values[key] = value
		}
	}
	config := Config{
		Root:            absoluteRoot,
		AssetsDirectory: filepath.Join(absoluteRoot, "assets"),
		DataDirectory:   filepath.Join(absoluteRoot, "data"),
	}
	if value, ok := values[buildWatchOutputWorldDirKey]; ok {
		resolved, err := resolveConfigPath(absoluteRoot, buildWatchOutputWorldDirKey, value)
		if err != nil {
			return Config{}, err
		}
		config.BuildWatchOutputWorldDir = resolved
	}
	if value, ok := values[packAssetsDirectoryKey]; ok {
		resolved, err := resolvePackDirectory(absoluteRoot, packAssetsDirectoryKey, value)
		if err != nil {
			return Config{}, err
		}
		config.AssetsDirectory = resolved
	}
	if value, ok := values[packDataDirectoryKey]; ok {
		resolved, err := resolvePackDirectory(absoluteRoot, packDataDirectoryKey, value)
		if err != nil {
			return Config{}, err
		}
		config.DataDirectory = resolved
	}
	return config, nil
}

func resolvePackDirectory(root, key, value string) (string, error) {
	resolved, err := resolveConfigPath(root, key, value)
	if err != nil {
		return "", err
	}
	buildDirectory := filepath.Join(root, "build")
	if resolved == root {
		return "", fmt.Errorf("%s must not be the workspace root", key)
	}
	if resolved == buildDirectory || strings.HasPrefix(resolved, buildDirectory+string(filepath.Separator)) {
		return "", fmt.Errorf("%s must not be inside the build directory", key)
	}
	return resolved, nil
}

func FindConfigRoot(startDir string) (string, bool, error) {
	dir, err := filepath.Abs(startDir)
	if err != nil {
		return "", false, err
	}
	for {
		path := filepath.Join(dir, "stc.json")
		info, err := os.Stat(path)
		if err == nil {
			if !info.Mode().IsRegular() {
				return "", false, fmt.Errorf("%s is not a regular file", path)
			}
			return dir, true, nil
		}
		if !errors.Is(err, fs.ErrNotExist) {
			return "", false, err
		}
		parent := filepath.Dir(dir)
		if parent == dir {
			return "", false, nil
		}
		dir = parent
	}
}

func readConfigValues(path string) (map[string]string, error) {
	content, err := os.ReadFile(path)
	if err != nil {
		if errors.Is(err, fs.ErrNotExist) {
			return map[string]string{}, nil
		}
		return nil, err
	}
	var file map[string]json.RawMessage
	if err := json.Unmarshal(content, &file); err != nil {
		return nil, fmt.Errorf("read %s: %w", path, err)
	}
	if file == nil {
		return nil, fmt.Errorf("read %s: top level must be an object", path)
	}
	values := make(map[string]string)
	for _, key := range []string{buildWatchOutputWorldDirKey, packAssetsDirectoryKey, packDataDirectoryKey} {
		raw, ok := file[key]
		if !ok {
			continue
		}
		value, err := configString(key, raw)
		if err != nil {
			return nil, fmt.Errorf("read %s: %w", path, err)
		}
		values[key] = value
	}
	return values, nil
}

func configString(key string, raw json.RawMessage) (string, error) {
	if strings.TrimSpace(string(raw)) == "null" {
		return "", fmt.Errorf("%s must be a string", key)
	}
	var value string
	if err := json.Unmarshal(raw, &value); err != nil {
		return "", fmt.Errorf("%s must be a string", key)
	}
	return value, nil
}

func resolveConfigPath(root, key, value string) (string, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return "", fmt.Errorf("%s must not be empty", key)
	}
	if filepath.IsAbs(trimmed) {
		return filepath.Clean(trimmed), nil
	}
	return filepath.Clean(filepath.Join(root, trimmed)), nil
}
