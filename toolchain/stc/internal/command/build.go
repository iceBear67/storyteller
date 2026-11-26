package command

import (
	"archive/zip"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"time"

	"github.com/spf13/cobra"

	"io.ib67.mods.storyteller/toolchain/internal/datapack"
	"io.ib67.mods.storyteller/toolchain/internal/itemrewrite"
	"io.ib67.mods.storyteller/toolchain/internal/workspace"
)

type buildOptions struct {
	root      string
	packName  string
	world     string
	assetsDir string
	dataDir   string
	watch     bool
}

func newBuildCommand() *cobra.Command {
	var world string
	var assetsDir string
	var dataDir string
	var watch bool
	command := &cobra.Command{
		Use:   "build [workspace]",
		Short: "Package a workspace into resource pack and data pack archives",
		Args:  cobra.MaximumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			target := "."
			if len(args) > 0 {
				target = args[0]
			}
			current, err := workspace.Open(target)
			if err != nil {
				return err
			}
			absoluteRoot, err := filepath.Abs(current.Root)
			if err != nil {
				return err
			}
			packName := filepath.Base(absoluteRoot)
			if packName == "" || packName == "." || packName == string(filepath.Separator) {
				return fmt.Errorf("cannot derive a pack name from %s", current.Root)
			}
			options := buildOptions{
				root:      current.Root,
				packName:  packName,
				world:     world,
				assetsDir: assetsDir,
				dataDir:   dataDir,
				watch:     watch,
			}
			logger := newLogger(cmd).With("build")
			build := func() error {
				outputs, err := buildWorkspace(options)
				if err != nil {
					return err
				}
				for _, output := range outputs {
					logger.Infof("wrote %s", output)
				}
				return nil
			}
			if err := build(); err != nil {
				return err
			}
			if !watch {
				return nil
			}
			watchLogger := logger.With("watch")
			watchLogger.Infof("watching %s", absoluteRoot)
			return watchWorkspace(options, build, watchLogger)
		},
	}
	command.Flags().StringVar(&world, "world", "", "World directory to deploy the packs into")
	command.Flags().StringVar(&assetsDir, "assets", "", "Resource pack source directory, defaults to the workspace assets directory")
	command.Flags().StringVar(&dataDir, "data", "", "Data pack source directory, defaults to the workspace data directory")
	command.Flags().BoolVar(&watch, "watch", false, "Rebuild when workspace files change")
	return command
}

func buildWorkspace(options buildOptions) ([]string, error) {
	current, err := workspace.Open(options.root)
	if err != nil {
		return nil, err
	}
	worldDir := options.world
	if worldDir == "" && options.watch {
		worldDir = current.Config.BuildWatchOutputWorldDir
	}
	if worldDir != "" {
		worldDir, err = filepath.Abs(worldDir)
		if err != nil {
			return nil, err
		}
		worldDir = filepath.Clean(worldDir)
		info, err := os.Stat(worldDir)
		if err != nil {
			return nil, err
		}
		if !info.IsDir() {
			return nil, fmt.Errorf("%s is not a directory", worldDir)
		}
		if filepath.Base(filepath.Dir(worldDir)) != "saves" {
			return nil, fmt.Errorf("world directory must be inside a saves directory: %s", worldDir)
		}
	}
	assetsDir, err := resolveSourceDirectory(current.Config.AssetsDirectory, options.assetsDir)
	if err != nil {
		return nil, err
	}
	dataDir, err := resolveSourceDirectory(current.Config.DataDirectory, options.dataDir)
	if err != nil {
		return nil, err
	}
	for _, directory := range []string{assetsDir, dataDir} {
		info, err := os.Stat(directory)
		if err != nil {
			return nil, err
		}
		if !info.IsDir() {
			return nil, fmt.Errorf("%s is not a directory", directory)
		}
	}
	assets, err := datapack.Load(assetsDir)
	if err != nil {
		return nil, err
	}
	data, err := datapack.Load(dataDir)
	if err != nil {
		return nil, err
	}
	if err := datapack.NewPipeline(itemrewrite.New()).Run(data); err != nil {
		return nil, err
	}
	if err := datapack.ExportAnimations(data, assets); err != nil {
		return nil, err
	}
	resourceMetadata := packTargetMetadata{
		description: current.Pack.Description,
		pack:        current.Pack.Resourcepack,
		extras: map[string]map[string]json.RawMessage{
			"filter":   current.Filter,
			"overlays": current.Overlays,
			"language": current.Language,
		},
	}
	dataMetadata := packTargetMetadata{
		description: current.Pack.Description,
		pack:        current.Pack.Datapack,
		extras: map[string]map[string]json.RawMessage{
			"features": current.Features,
			"filter":   current.Filter,
			"overlays": current.Overlays,
		},
	}
	packs := []struct {
		name     string
		prefix   string
		files    *datapack.Pack
		metadata packTargetMetadata
	}{
		{"assets.zip", "assets", assets, resourceMetadata},
		{"data.zip", "data", data, dataMetadata},
	}
	if worldDir == "" {
		buildDir := filepath.Join(current.Root, "build")
		if err := os.MkdirAll(buildDir, 0o755); err != nil {
			return nil, err
		}
		outputs := make([]string, 0, len(packs))
		for _, item := range packs {
			destination := filepath.Join(buildDir, item.name)
			if err := writeArchive(destination, item.prefix, item.metadata, item.files); err != nil {
				return nil, err
			}
			outputs = append(outputs, destination)
		}
		return outputs, nil
	}
	minecraftRoot := filepath.Dir(filepath.Dir(worldDir))
	targets := []struct {
		destination string
		prefix      string
		files       *datapack.Pack
		metadata    packTargetMetadata
	}{
		{
			filepath.Join(minecraftRoot, "resourcepacks", options.packName),
			"assets",
			assets,
			resourceMetadata,
		},
		{
			filepath.Join(worldDir, "datapacks", options.packName),
			"data",
			data,
			dataMetadata,
		},
	}
	outputs := make([]string, 0, len(targets))
	for _, target := range targets {
		if err := writePackDirectory(target.destination, target.prefix, target.metadata, target.files); err != nil {
			return nil, err
		}
		outputs = append(outputs, target.destination)
	}
	return outputs, nil
}

type packTargetMetadata struct {
	description json.RawMessage
	pack        map[string]json.RawMessage
	extras      map[string]map[string]json.RawMessage
}

func resolveSourceDirectory(defaultDir, override string) (string, error) {
	if override == "" {
		return defaultDir, nil
	}
	return filepath.Abs(override)
}

func writeArchive(destination, prefix string, metadata packTargetMetadata, files *datapack.Pack) (err error) {
	file, err := os.Create(destination)
	if err != nil {
		return err
	}
	defer func() {
		if err != nil {
			file.Close()
			os.Remove(destination)
		}
	}()
	encoded, err := encodePackMetadata(metadata)
	if err != nil {
		return err
	}
	writer := zip.NewWriter(file)
	header := &zip.FileHeader{Name: "pack.mcmeta", Method: zip.Deflate}
	header.Modified = time.Now()
	header.SetMode(0o644)
	metaWriter, err := writer.CreateHeader(header)
	if err != nil {
		return err
	}
	if _, err := metaWriter.Write(encoded); err != nil {
		return err
	}
	if err := writeArchiveFiles(writer, prefix, files); err != nil {
		return err
	}
	if err := writer.Close(); err != nil {
		return err
	}
	return file.Close()
}

func writeArchiveFiles(writer *zip.Writer, prefix string, files *datapack.Pack) error {
	for _, name := range files.Paths() {
		content, err := files.Read(name)
		if err != nil {
			return err
		}
		header := &zip.FileHeader{Name: prefix + "/" + name, Method: zip.Deflate}
		header.Modified = files.ModTime(name)
		header.SetMode(files.Mode(name).Perm())
		entryWriter, err := writer.CreateHeader(header)
		if err != nil {
			return err
		}
		if _, err := entryWriter.Write(content); err != nil {
			return err
		}
	}
	return nil
}

func writePackDirectory(destination, prefix string, metadata packTargetMetadata, files *datapack.Pack) error {
	if err := os.MkdirAll(destination, 0o755); err != nil {
		return err
	}
	if err := os.RemoveAll(filepath.Join(destination, "pack.mcmeta")); err != nil {
		return err
	}
	if err := os.RemoveAll(filepath.Join(destination, prefix)); err != nil {
		return err
	}
	encoded, err := encodePackMetadata(metadata)
	if err != nil {
		return err
	}
	if err := os.WriteFile(filepath.Join(destination, "pack.mcmeta"), encoded, 0o644); err != nil {
		return err
	}
	for _, name := range files.Paths() {
		content, err := files.Read(name)
		if err != nil {
			return err
		}
		target := filepath.Join(destination, prefix, filepath.FromSlash(name))
		if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
			return err
		}
		if err := os.WriteFile(target, content, files.Mode(name).Perm()); err != nil {
			return err
		}
	}
	return nil
}

func encodePackMetadata(meta packTargetMetadata) ([]byte, error) {
	pack := make(map[string]json.RawMessage, len(meta.pack)+1)
	for key, value := range meta.pack {
		pack[key] = value
	}
	pack["description"] = meta.description
	encodedPack, err := json.Marshal(pack)
	if err != nil {
		return nil, err
	}
	root := map[string]json.RawMessage{
		"pack": encodedPack,
	}
	for key, value := range meta.extras {
		if value == nil {
			continue
		}
		encodedExtra, err := json.Marshal(value)
		if err != nil {
			return nil, err
		}
		root[key] = encodedExtra
	}
	return json.Marshal(root)
}
