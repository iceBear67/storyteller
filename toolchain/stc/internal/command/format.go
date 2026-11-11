package command

import (
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"strings"

	"github.com/spf13/cobra"

	"io.ib67.mods.storyteller/toolchain/internal/dialog"
	"io.ib67.mods.storyteller/toolchain/internal/workspace"
)

func newFormatCommand() *cobra.Command {
	return &cobra.Command{
		Use:   "fmt [path|-]",
		Short: "Format dialog scripts in a file or directory",
		Args:  cobra.MaximumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			target := "."
			if len(args) > 0 {
				target = args[0]
			}
			if target == "-" {
				content, err := io.ReadAll(cmd.InOrStdin())
				if err != nil {
					return err
				}
				_, err = io.WriteString(cmd.OutOrStdout(), dialog.Format(string(content)))
				return err
			}
			info, err := os.Stat(target)
			if err != nil {
				return err
			}
			if info.IsDir() {
				root := target
				marker := filepath.Join(target, "pack.mcmeta")
				markerInfo, markerErr := os.Stat(marker)
				if markerErr != nil && !errors.Is(markerErr, fs.ErrNotExist) {
					return markerErr
				}
				if markerErr == nil && !markerInfo.IsDir() {
					current, err := workspace.Open(target)
					if err != nil {
						return err
					}
					root = current.Config.DataDirectory
				}
				return formatDirectory(root, cmd.OutOrStdout())
			}
			if !info.Mode().IsRegular() {
				return fmt.Errorf("%s is not a regular file", target)
			}
			return formatFile(target, cmd.OutOrStdout())
		},
	}
}

func formatDirectory(root string, out io.Writer) error {
	return filepath.WalkDir(root, func(path string, entry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		if entry.IsDir() {
			if path != root && strings.HasPrefix(entry.Name(), ".") {
				return fs.SkipDir
			}
			return nil
		}
		if !entry.Type().IsRegular() || !strings.EqualFold(filepath.Ext(entry.Name()), ".txt") {
			return nil
		}
		return formatFile(path, out)
	})
}

func formatFile(path string, out io.Writer) error {
	info, err := os.Stat(path)
	if err != nil {
		return err
	}
	content, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	formatted := dialog.Format(string(content))
	if formatted == string(content) {
		return nil
	}
	if err := os.WriteFile(path, []byte(formatted), info.Mode().Perm()); err != nil {
		return err
	}
	_, err = fmt.Fprintf(out, "formatted %s\n", path)
	return err
}
