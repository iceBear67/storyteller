package server

import (
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"testing"

	"github.com/tliron/glsp"
)

func writeConfig(t *testing.T, root, content string) {
	t.Helper()
	if err := os.WriteFile(filepath.Join(root, "stc.json"), []byte(content), 0o644); err != nil {
		t.Fatal(err)
	}
}

func TestContextUsesConfiguredDataDirectory(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, `{"pack.dataDirectory":"packdata"}`)
	dialogDir := filepath.Join(root, "packdata", "alpha", "dialog", "chapter")
	if err := os.MkdirAll(dialogDir, 0o755); err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(dialogDir, "one.txt")
	context, err := contextForURI(fileURI(path))
	if err != nil {
		t.Fatal(err)
	}
	if !context.hasDataDir || context.dataDir != filepath.Join(root, "packdata") {
		t.Fatalf("unexpected data directory %q (%v)", context.dataDir, context.hasDataDir)
	}
	if !context.hasScriptID || context.scriptID != "chapter/one" {
		t.Fatalf("unexpected script ID %q (%v)", context.scriptID, context.hasScriptID)
	}
}

func TestContextRejectsMalformedConfig(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, `{`)
	dialogDir := filepath.Join(root, "data", "demo", "dialog")
	if err := os.MkdirAll(dialogDir, 0o755); err != nil {
		t.Fatal(err)
	}
	if _, err := contextForURI(fileURI(filepath.Join(dialogDir, "start.txt"))); err == nil {
		t.Fatal("expected an error for a malformed config")
	}
}

func TestDidOpenRejectsMalformedConfig(t *testing.T) {
	root := t.TempDir()
	writeConfig(t, root, `{`)
	dialogDir := filepath.Join(root, "data", "demo", "dialog")
	if err := os.MkdirAll(dialogDir, 0o755); err != nil {
		t.Fatal(err)
	}
	uri := fileURI(filepath.Join(dialogDir, "start.txt"))
	s := New()
	handler := s.Handler()
	send(t, handler, "initialize", `{"capabilities":{}}`)
	params := fmt.Sprintf(`{"textDocument":{"uri":%q,"languageId":"storyteller-dialog","version":1,"text":"Hello\n"}}`, uri)
	_, validMethod, validParams, err := handler.Handle(&glsp.Context{
		Method: "textDocument/didOpen",
		Params: json.RawMessage(params),
		Notify: func(string, any) {},
	})
	if !validMethod || !validParams {
		t.Fatalf("invalid request %v %v", validMethod, validParams)
	}
	if err == nil {
		t.Fatal("expected didOpen to fail for a malformed config")
	}
}

func TestPathFromURIHandlesWindowsDriveAndUNC(t *testing.T) {
	drivePath, ok := pathFromURI("file:///c%3A/pack/data/demo/dialog/start.txt")
	if !ok || drivePath != filepath.FromSlash("c:/pack/data/demo/dialog/start.txt") {
		t.Fatalf("unexpected Windows drive path %q (%v)", drivePath, ok)
	}
	upperDrive, ok := pathFromURI("file:///D:/pack/data/demo/dialog/start.txt")
	if !ok || upperDrive != filepath.FromSlash("D:/pack/data/demo/dialog/start.txt") {
		t.Fatalf("unexpected uppercase Windows drive path %q (%v)", upperDrive, ok)
	}
	uncPath, ok := pathFromURI("file://server/share/pack/data/demo/dialog/start.txt")
	if !ok || uncPath != filepath.FromSlash("//server/share/pack/data/demo/dialog/start.txt") {
		t.Fatalf("unexpected UNC path %q (%v)", uncPath, ok)
	}
}
