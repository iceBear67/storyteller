package command

import (
	"bytes"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func runCommandInput(t *testing.T, input string, args ...string) (string, error) {
	t.Helper()
	root := NewRoot()
	var output bytes.Buffer
	root.SetOut(&output)
	root.SetErr(&output)
	root.SetIn(strings.NewReader(input))
	root.SetArgs(args)
	err := root.Execute()
	return output.String(), err
}

func TestFormatFile(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"script.txt": "Alice :hi#comment\n[say hi]",
	})
	path := filepath.Join(dir, "script.txt")
	output, err := runCommand(t, "fmt", path)
	if err != nil {
		t.Fatalf("fmt failed: %v (%s)", err, output)
	}
	content, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	want := "Alice: hi # comment\n\n[say hi]\n"
	if string(content) != want {
		t.Fatalf("unexpected content %q", content)
	}
	if !strings.Contains(output, "formatted "+path) {
		t.Fatalf("unexpected output %q", output)
	}
	second, err := runCommand(t, "fmt", path)
	if err != nil {
		t.Fatal(err)
	}
	if second != "" {
		t.Fatalf("expected no output for an already formatted file, got %q", second)
	}
}

func TestFormatDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"nested/one.txt":   "Alice:hi",
		"nested/two.txt":   "#note",
		"nested/keep.json": "{}",
	})
	if _, err := runCommand(t, "fmt", dir); err != nil {
		t.Fatal(err)
	}
	content, err := os.ReadFile(filepath.Join(dir, "nested", "one.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "Alice: hi\n" {
		t.Fatalf("unexpected content %q", content)
	}
	content, err = os.ReadFile(filepath.Join(dir, "nested", "two.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "# note\n" {
		t.Fatalf("unexpected content %q", content)
	}
	content, err = os.ReadFile(filepath.Join(dir, "nested", "keep.json"))
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "{}" {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestFormatWorkspaceUsesDataDirectory(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"pack.mcmeta":                   validPackMetadata,
		"stc.json":                      `{"pack.dataDirectory":"scripts"}`,
		"scripts/demo/dialog/start.txt": "Alice:hi",
		"other/note.txt":                "Alice:hi",
	})
	if _, err := runCommand(t, "fmt", dir); err != nil {
		t.Fatal(err)
	}
	script, err := os.ReadFile(filepath.Join(dir, "scripts", "demo", "dialog", "start.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(script) != "Alice: hi\n" {
		t.Fatalf("unexpected script content %q", script)
	}
	other, err := os.ReadFile(filepath.Join(dir, "other", "note.txt"))
	if err != nil {
		t.Fatal(err)
	}
	if string(other) != "Alice:hi" {
		t.Fatalf("file outside the data directory was changed: %q", other)
	}
}

func TestFormatStdin(t *testing.T) {
	output, err := runCommandInput(t, "Alice:hi", "fmt", "-")
	if err != nil {
		t.Fatal(err)
	}
	if output != "Alice: hi\n" {
		t.Fatalf("unexpected output %q", output)
	}
}

func TestFormatToleratesSyntaxErrors(t *testing.T) {
	dir := createWorkspace(t, map[string]string{
		"broken.txt": "(unclosed Alice: hi",
	})
	path := filepath.Join(dir, "broken.txt")
	if _, err := runCommand(t, "fmt", path); err != nil {
		t.Fatal(err)
	}
	content, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if string(content) != "(unclosed Alice: hi\n" {
		t.Fatalf("unexpected content %q", content)
	}
}
