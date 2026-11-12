package command

import (
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/fsnotify/fsnotify"

	"io.ib67.mods.storyteller/toolchain/internal/logging"
	"io.ib67.mods.storyteller/toolchain/internal/workspace"
)

func watchWorkspace(root string, rebuild func() error, logger *logging.Logger) error {
	absoluteRoot, err := filepath.Abs(root)
	if err != nil {
		return err
	}
	watcher, err := fsnotify.NewWatcher()
	if err != nil {
		return err
	}
	defer watcher.Close()

	dataDir := ""
	addWatches := func() error {
		current, err := workspace.LoadConfig(absoluteRoot)
		if err != nil {
			return err
		}
		dataDir = current.DataDirectory
		for _, directory := range []string{absoluteRoot, filepath.Join(absoluteRoot, "assets"), dataDir} {
			info, err := os.Stat(directory)
			if err != nil {
				if errors.Is(err, fs.ErrNotExist) {
					continue
				}
				return err
			}
			if !info.IsDir() {
				continue
			}
			if err := filepath.WalkDir(directory, func(path string, entry fs.DirEntry, walkErr error) error {
				if walkErr != nil {
					return walkErr
				}
				if !entry.IsDir() {
					return nil
				}
				return watcher.Add(path)
			}); err != nil {
				return err
			}
		}
		return nil
	}
	if err := addWatches(); err != nil {
		return err
	}

	timer := time.NewTimer(time.Hour)
	if !timer.Stop() {
		<-timer.C
	}
	for {
		select {
		case event, ok := <-watcher.Events:
			if !ok {
				return nil
			}
			if !watchRelevant(event.Name, absoluteRoot, dataDir) {
				continue
			}
			logger.Debugf("changed %s", event.Name)
			if err := addWatches(); err != nil {
				logger.Errorf("cannot refresh watched directories: %v", err)
			}
			if !timer.Stop() {
				select {
				case <-timer.C:
				default:
				}
			}
			timer.Reset(200 * time.Millisecond)
		case err, ok := <-watcher.Errors:
			if !ok {
				return nil
			}
			logger.Errorf("watch error: %v", err)
		case <-timer.C:
			logger.Infof("rebuilding")
			if err := rebuild(); err != nil {
				logger.Errorf("rebuild failed: %v", err)
				continue
			}
			logger.Infof("build finished")
		}
	}
}

func watchRelevant(name, root, dataDir string) bool {
	cleaned := filepath.Clean(name)
	for _, path := range []string{
		filepath.Join(root, "pack.mcmeta"),
		filepath.Join(root, "stc.json"),
		filepath.Join(root, ".stc", "overrides.json"),
	} {
		if cleaned == path {
			return true
		}
	}
	for _, directory := range []string{filepath.Join(root, "assets"), dataDir} {
		if directory == "" {
			continue
		}
		if cleaned == directory || strings.HasPrefix(cleaned, directory+string(filepath.Separator)) {
			return true
		}
	}
	return false
}
