package command

import (
	"fmt"

	"github.com/spf13/cobra"

	"io.ib67.mods.storyteller/toolchain/internal/logging"
)

func NewRoot() *cobra.Command {
	root := &cobra.Command{
		Use:           "stc",
		Short:         "Story compiler tools for Storyteller",
		SilenceUsage:  true,
		SilenceErrors: true,
		PersistentPreRunE: func(cmd *cobra.Command, _ []string) error {
			theme, err := cmd.Flags().GetString("log-theme")
			if err != nil {
				return err
			}
			if _, ok := logging.ParseTheme(theme); !ok {
				return fmt.Errorf("unknown log theme %q, expected auto, dark, light or none", theme)
			}
			color, err := cmd.Flags().GetString("color")
			if err != nil {
				return err
			}
			if _, ok := parseColor(color); !ok {
				return fmt.Errorf("unknown color mode %q, expected auto, always or never", color)
			}
			return nil
		},
	}
	root.PersistentFlags().String("log-theme", string(logging.ThemeAuto), "Log color theme: auto, dark, light or none")
	root.PersistentFlags().String("color", "auto", "When to colorize logs: auto, always or never")
	root.PersistentFlags().BoolP("verbose", "v", false, "Include debug log messages")
	root.AddCommand(newLSPCommand(), newLintCommand(), newBuildCommand(), newFormatCommand())
	return root
}

func newLogger(cmd *cobra.Command) *logging.Logger {
	level := logging.Info
	if verbose, err := cmd.Flags().GetBool("verbose"); err == nil && verbose {
		level = logging.Debug
	}
	theme := logging.ThemeAuto
	if value, err := cmd.Flags().GetString("log-theme"); err == nil {
		if parsed, ok := logging.ParseTheme(value); ok {
			theme = parsed
		}
	}
	var color *bool
	if value, err := cmd.Flags().GetString("color"); err == nil {
		if parsed, ok := parseColor(value); ok {
			color = parsed
		}
	}
	return logging.New(cmd.ErrOrStderr(), logging.Options{Theme: theme, Level: level, Color: color})
}

func parseColor(value string) (*bool, bool) {
	enabled := true
	disabled := false
	switch value {
	case "auto":
		return nil, true
	case "always":
		return &enabled, true
	case "never":
		return &disabled, true
	default:
		return nil, false
	}
}

func ReportError(cmd *cobra.Command, err error) {
	newLogger(cmd).Errorf("%v", err)
}
