package datapack

import (
	"fmt"
	"io/fs"
	"os"
	"path"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

type Pack struct {
	root    string
	entries map[string]*entry
}

type entry struct {
	info    fs.FileInfo
	content []byte
	written bool
	removed bool
}

func Load(root string) (*Pack, error) {
	absolute, err := filepath.Abs(root)
	if err != nil {
		return nil, err
	}
	info, err := os.Stat(absolute)
	if err != nil {
		return nil, err
	}
	if !info.IsDir() {
		return nil, fmt.Errorf("%s is not a directory", absolute)
	}
	pack := &Pack{root: absolute, entries: make(map[string]*entry)}
	err = filepath.WalkDir(absolute, func(current string, currentEntry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		if currentEntry.IsDir() {
			return nil
		}
		info, err := currentEntry.Info()
		if err != nil {
			return err
		}
		if !info.Mode().IsRegular() {
			return nil
		}
		relative, err := filepath.Rel(absolute, current)
		if err != nil {
			return err
		}
		pack.entries[filepath.ToSlash(relative)] = &entry{info: info}
		return nil
	})
	if err != nil {
		return nil, err
	}
	return pack, nil
}

func (p *Pack) Paths() []string {
	names := make([]string, 0, len(p.entries))
	for name, current := range p.entries {
		if current.removed {
			continue
		}
		names = append(names, name)
	}
	sort.Strings(names)
	return names
}

func (p *Pack) Read(name string) ([]byte, error) {
	if err := checkPath(name); err != nil {
		return nil, err
	}
	current, ok := p.entries[name]
	if !ok || current.removed {
		return nil, fmt.Errorf("%s: file does not exist", name)
	}
	if current.written {
		return current.content, nil
	}
	return os.ReadFile(filepath.Join(p.root, filepath.FromSlash(name)))
}

func (p *Pack) Write(name string, content []byte) error {
	if err := checkPath(name); err != nil {
		return err
	}
	current, ok := p.entries[name]
	if !ok {
		current = &entry{}
		p.entries[name] = current
	}
	current.content = content
	current.written = true
	current.removed = false
	return nil
}

func (p *Pack) Delete(name string) error {
	if err := checkPath(name); err != nil {
		return err
	}
	current, ok := p.entries[name]
	if !ok {
		return nil
	}
	current.content = nil
	current.written = false
	current.removed = true
	return nil
}

func (p *Pack) Mode(name string) fs.FileMode {
	if current, ok := p.entries[name]; ok && current.info != nil {
		return current.info.Mode()
	}
	return 0o644
}

func (p *Pack) ModTime(name string) time.Time {
	if current, ok := p.entries[name]; ok && current.info != nil {
		return current.info.ModTime()
	}
	return time.Now()
}

func checkPath(name string) error {
	if name == "" {
		return fmt.Errorf("pack path must not be empty")
	}
	if strings.Contains(name, "\\") {
		return fmt.Errorf("pack path %q must use forward slashes", name)
	}
	if path.IsAbs(name) {
		return fmt.Errorf("pack path %q must be relative", name)
	}
	cleaned := path.Clean(name)
	if cleaned != name || cleaned == "." || cleaned == ".." || strings.HasPrefix(cleaned, "../") {
		return fmt.Errorf("pack path %q must stay inside the pack", name)
	}
	return nil
}
