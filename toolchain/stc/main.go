package main

import (
	"os"

	"io.ib67.mods.storyteller/toolchain/internal/command"
)

func main() {
	root := command.NewRoot()
	if err := root.Execute(); err != nil {
		command.ReportError(root, err)
		os.Exit(1)
	}
}
