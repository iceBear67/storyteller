package datapack

import (
	"os"
	"path/filepath"
	"testing"
)

func createPack(t *testing.T, files map[string]string) string {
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
	return dir
}

func TestLoadReadsFiles(t *testing.T) {
	dir := createPack(t, map[string]string{
		"demo/file.txt":        "hello",
		"demo/nested/file.txt": "nested",
	})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	paths := pack.Paths()
	expected := []string{"demo/file.txt", "demo/nested/file.txt"}
	if len(paths) != len(expected) {
		t.Fatalf("unexpected paths %v", paths)
	}
	for i := range expected {
		if paths[i] != expected[i] {
			t.Fatalf("unexpected paths %v", paths)
		}
	}
	content, err := pack.Read("demo/file.txt")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "hello" {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestWriteReplacesAndAdds(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "old"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	if err := pack.Write("demo/file.txt", []byte("new")); err != nil {
		t.Fatal(err)
	}
	if err := pack.Write("demo/generated/file.txt", []byte("generated")); err != nil {
		t.Fatal(err)
	}
	content, err := pack.Read("demo/file.txt")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "new" {
		t.Fatalf("unexpected content %q", content)
	}
	content, err = pack.Read("demo/generated/file.txt")
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "generated" {
		t.Fatalf("unexpected content %q", content)
	}
	if len(pack.Paths()) != 2 {
		t.Fatalf("unexpected paths %v", pack.Paths())
	}
}

func TestDeleteRemoves(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "value"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	if err := pack.Delete("demo/file.txt"); err != nil {
		t.Fatal(err)
	}
	if len(pack.Paths()) != 0 {
		t.Fatalf("unexpected paths %v", pack.Paths())
	}
	if _, err := pack.Read("demo/file.txt"); err == nil {
		t.Fatal("expected deleted file to be unreadable")
	}
}

func TestRejectsEscapingPaths(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "value"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	for _, name := range []string{"/absolute.txt", "../escape.txt", "demo/../escape.txt", "", "demo\\file.txt"} {
		if err := pack.Write(name, []byte("value")); err == nil {
			t.Fatalf("expected %q to be rejected", name)
		}
		if _, err := pack.Read(name); err == nil {
			t.Fatalf("expected %q to be rejected", name)
		}
	}
}
