package command

import (
	"path/filepath"
	"testing"
)

func TestWatchRelevant(t *testing.T) {
	root := filepath.Join("tmp", "workspace")
	assetsDir := filepath.Join(root, "assets")
	dataDir := filepath.Join(root, "scripts")
	cases := []struct {
		name  string
		match bool
	}{
		{filepath.Join(root, "pack.mcmeta"), true},
		{filepath.Join(root, "stc.json"), true},
		{filepath.Join(root, ".stc", "overrides.json"), true},
		{filepath.Join(root, "assets"), true},
		{filepath.Join(root, "assets", "demo", "file.txt"), true},
		{filepath.Join(root, "data", "demo", "dialog", "start.txt"), false},
		{filepath.Join(dataDir, "demo", "dialog", "start.txt"), true},
		{filepath.Join(root, "build", "assets.zip"), false},
		{filepath.Join(root, "other.txt"), false},
	}
	for _, test := range cases {
		if got := watchRelevant(test.name, root, assetsDir, dataDir); got != test.match {
			t.Fatalf("watchRelevant(%q) = %v, want %v", test.name, got, test.match)
		}
	}
}

func TestWatchRelevantUsesOverriddenDirectories(t *testing.T) {
	root := filepath.Join("tmp", "workspace")
	assetsDir := filepath.Join("tmp", "external-assets")
	dataDir := filepath.Join("tmp", "external-data")
	cases := []struct {
		name  string
		match bool
	}{
		{filepath.Join(root, "assets", "demo", "file.txt"), false},
		{filepath.Join(root, "data", "demo", "dialog", "start.txt"), false},
		{filepath.Join(assetsDir, "demo", "file.txt"), true},
		{filepath.Join(dataDir, "demo", "dialog", "start.txt"), true},
	}
	for _, test := range cases {
		if got := watchRelevant(test.name, root, assetsDir, dataDir); got != test.match {
			t.Fatalf("watchRelevant(%q) = %v, want %v", test.name, got, test.match)
		}
	}
}
