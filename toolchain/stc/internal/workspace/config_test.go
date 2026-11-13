package workspace

import (
	"encoding/json"
	"os"
	"path/filepath"
	"testing"
)

func writeConfig(t *testing.T, dir, name, content string) {
	t.Helper()
	path := filepath.Join(dir, filepath.FromSlash(name))
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, []byte(content), 0o644); err != nil {
		t.Fatal(err)
	}
}

func TestLoadConfigDefaults(t *testing.T) {
	root := t.TempDir()
	config, err := LoadConfig(root)
	if err != nil {
		t.Fatal(err)
	}
	if config.Root != root {
		t.Fatalf("unexpected root %q", config.Root)
	}
	if config.AssetsDirectory != filepath.Join(root, "assets") {
		t.Fatalf("unexpected assets directory %q", config.AssetsDirectory)
	}
	if config.DataDirectory != filepath.Join(root, "data") {
		t.Fatalf("unexpected data directory %q", config.DataDirectory)
	}
	if config.BuildWatchOutputWorldDir != "" {
		t.Fatalf("unexpected output world directory %q", config.BuildWatchOutputWorldDir)
	}
}

func TestLoadConfigMergesOverrides(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, "stc.json", `{"build.watch.outputWorldDir":"shared","pack.dataDirectory":"scripts","pack.assetsDirectory":"resources"}`)
	writeConfig(t, root, ".stc/overrides.json", `{"build.watch.outputWorldDir":"local","pack.assetsDirectory":"local-resources"}`)
	config, err := LoadConfig(root)
	if err != nil {
		t.Fatal(err)
	}
	if config.BuildWatchOutputWorldDir != filepath.Join(root, "local") {
		t.Fatalf("unexpected output world directory %q", config.BuildWatchOutputWorldDir)
	}
	if config.DataDirectory != filepath.Join(root, "scripts") {
		t.Fatalf("unexpected data directory %q", config.DataDirectory)
	}
	if config.AssetsDirectory != filepath.Join(root, "local-resources") {
		t.Fatalf("unexpected assets directory %q", config.AssetsDirectory)
	}
}

func TestLoadConfigReadsOverridesOnly(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, ".stc/overrides.json", `{"pack.dataDirectory":"scripts"}`)
	config, err := LoadConfig(root)
	if err != nil {
		t.Fatal(err)
	}
	if config.DataDirectory != filepath.Join(root, "scripts") {
		t.Fatalf("unexpected data directory %q", config.DataDirectory)
	}
}

func TestLoadConfigKeepsAbsolutePaths(t *testing.T) {
	root := t.TempDir()
	absolute := filepath.Join(t.TempDir(), "World")
	encoded, err := json.Marshal(absolute)
	if err != nil {
		t.Fatal(err)
	}
	writeConfig(t, root, "stc.json", `{"build.watch.outputWorldDir":`+string(encoded)+`}`)
	config, err := LoadConfig(root)
	if err != nil {
		t.Fatal(err)
	}
	if config.BuildWatchOutputWorldDir != absolute {
		t.Fatalf("unexpected output world directory %q", config.BuildWatchOutputWorldDir)
	}
}

func TestLoadConfigRejectsInvalidFiles(t *testing.T) {
	cases := []string{
		`not json`,
		`[]`,
		`"text"`,
		`null`,
		`{"build.watch.outputWorldDir":null}`,
		`{"build.watch.outputWorldDir":5}`,
		`{"build.watch.outputWorldDir":""}`,
		`{"build.watch.outputWorldDir":"   "}`,
		`{"pack.dataDirectory":false}`,
		`{"pack.dataDirectory":"."}`,
		`{"pack.dataDirectory":"build"}`,
		`{"pack.dataDirectory":"build/nested"}`,
		`{"pack.assetsDirectory":false}`,
		`{"pack.assetsDirectory":"."}`,
		`{"pack.assetsDirectory":"build"}`,
		`{"pack.assetsDirectory":"build/nested"}`,
	}
	for _, content := range cases {
		root := t.TempDir()
		writeConfig(t, root, "stc.json", content)
		if _, err := LoadConfig(root); err == nil {
			t.Fatalf("expected error for %s", content)
		}
	}
}

func TestLoadConfigRejectsInvalidOverrides(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, "stc.json", "{}")
	writeConfig(t, root, ".stc/overrides.json", `{"pack.dataDirectory":[]}`)
	if _, err := LoadConfig(root); err == nil {
		t.Fatal("expected an error for an invalid override")
	}
}

func TestLoadConfigIgnoresUnknownKeys(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, "stc.json", `{"unknown.key":{"nested":true}}`)
	config, err := LoadConfig(root)
	if err != nil {
		t.Fatal(err)
	}
	if config.DataDirectory != filepath.Join(root, "data") {
		t.Fatalf("unexpected data directory %q", config.DataDirectory)
	}
}

func TestFindConfigRoot(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, "stc.json", "{}")
	nested := filepath.Join(root, "one", "two")
	if err := os.MkdirAll(nested, 0o755); err != nil {
		t.Fatal(err)
	}
	found, ok, err := FindConfigRoot(nested)
	if err != nil {
		t.Fatal(err)
	}
	if !ok || found != root {
		t.Fatalf("unexpected result %q %v", found, ok)
	}
	if _, ok, err := FindConfigRoot(t.TempDir()); err != nil || ok {
		t.Fatalf("unexpected result %v %v", ok, err)
	}
}

func TestFindConfigRootRejectsDirectory(t *testing.T) {
	root := t.TempDir()
	if err := os.Mkdir(filepath.Join(root, "stc.json"), 0o755); err != nil {
		t.Fatal(err)
	}
	if _, _, err := FindConfigRoot(root); err == nil {
		t.Fatal("expected an error for a config directory")
	}
}
