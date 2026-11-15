package server

import (
	"net/url"
	"path/filepath"
	"strings"

	"io.ib67.mods.storyteller/toolchain/internal/workspace"
)

type documentContext struct {
	path        string
	dataDir     string
	scriptID    string
	hasDataDir  bool
	hasScriptID bool
}

func pathFromURI(uri string) (string, bool) {
	parsed, err := url.Parse(uri)
	if err != nil || parsed.Scheme != "file" {
		return "", false
	}
	path := parsed.Path
	if path == "" {
		path = parsed.Opaque
	}
	if path == "" {
		return "", false
	}
	if parsed.Host != "" {
		if !strings.HasPrefix(path, "/") {
			path = "/" + path
		}
		return filepath.FromSlash("//" + parsed.Host + path), true
	}
	if hasWindowsDrivePrefix(path) {
		path = path[1:]
	}
	return filepath.FromSlash(path), true
}

func hasWindowsDrivePrefix(path string) bool {
	if len(path) < 3 || path[0] != '/' || path[2] != ':' {
		return false
	}
	letter := path[1]
	isDrive := (letter >= 'a' && letter <= 'z') || (letter >= 'A' && letter <= 'Z')
	return isDrive && (len(path) == 3 || path[3] == '/')
}

func contextForURI(uri string) (documentContext, error) {
	path, ok := pathFromURI(uri)
	if !ok {
		return documentContext{}, nil
	}
	context := documentContext{path: path}
	root, found, err := workspace.FindConfigRoot(filepath.Dir(path))
	if err != nil {
		return documentContext{}, err
	}
	if found {
		config, err := workspace.LoadConfig(root)
		if err != nil {
			return documentContext{}, err
		}
		context.dataDir = config.DataDirectory
		context.hasDataDir = true
	} else {
		context.dataDir, context.hasDataDir = inferDataDir(path)
	}
	if context.hasDataDir {
		context.scriptID, context.hasScriptID = scriptIDFromDataDir(context.dataDir, path)
	}
	return context, nil
}

func inferDataDir(path string) (string, bool) {
	segments := strings.Split(filepath.ToSlash(path), "/")
	dataDir := ""
	found := false
	for i := 0; i+3 < len(segments); i++ {
		if segments[i] != "data" || segments[i+2] != "dialog" {
			continue
		}
		dataDir = filepath.FromSlash(strings.Join(segments[:i+1], "/"))
		found = true
	}
	return dataDir, found
}

func scriptIDFromDataDir(dataDir, path string) (string, bool) {
	relative, err := filepath.Rel(dataDir, path)
	if err != nil {
		return "", false
	}
	if relative == ".." || strings.HasPrefix(relative, ".."+string(filepath.Separator)) {
		return "", false
	}
	segments := strings.Split(filepath.ToSlash(relative), "/")
	if len(segments) < 3 || segments[1] != "dialog" {
		return "", false
	}
	remainder := strings.Join(segments[2:], "/")
	if remainder == ".txt" || !strings.HasSuffix(remainder, ".txt") {
		return "", false
	}
	return strings.TrimSuffix(remainder, ".txt"), true
}
