package logging

import (
	"fmt"
	"io"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

type Level int

const (
	Debug Level = iota
	Info
	Warning
	Error
)

type Theme string

const (
	ThemeAuto  Theme = "auto"
	ThemeDark  Theme = "dark"
	ThemeLight Theme = "light"
	ThemeNone  Theme = "none"
)

func ParseTheme(value string) (Theme, bool) {
	switch Theme(value) {
	case ThemeAuto, ThemeDark, ThemeLight, ThemeNone:
		return Theme(value), true
	default:
		return ThemeAuto, false
	}
}

type Options struct {
	Theme Theme
	Level Level
	Color *bool
}

type palette struct {
	time   string
	name   string
	levels [4]string
}

var darkPalette = palette{
	time:   "240",
	name:   "109",
	levels: [4]string{"244", "81", "214", "203"},
}

var lightPalette = palette{
	time:   "242",
	name:   "25",
	levels: [4]string{"242", "26", "130", "160"},
}

var levelLabels = [4]string{"DEBUG", "INFO ", "WARN ", "ERROR"}

type Logger struct {
	out     io.Writer
	mu      *sync.Mutex
	palette *palette
	color   bool
	level   Level
	name    string
}

func New(out io.Writer, options Options) *Logger {
	selected := paletteFor(options.Theme)
	color := selected != nil
	if options.Color != nil {
		color = *options.Color && selected != nil
	} else if color {
		color = os.Getenv("NO_COLOR") == "" && isTerminal(out)
	}
	return &Logger{
		out:     out,
		mu:      &sync.Mutex{},
		palette: selected,
		color:   color,
		level:   options.Level,
	}
}

func paletteFor(theme Theme) *palette {
	switch theme {
	case ThemeNone:
		return nil
	case ThemeLight:
		return &lightPalette
	case ThemeDark:
		return &darkPalette
	default:
		if lightBackground() {
			return &lightPalette
		}
		return &darkPalette
	}
}

func lightBackground() bool {
	value := os.Getenv("COLORFGBG")
	if value == "" {
		return false
	}
	parts := strings.Split(value, ";")
	background, err := strconv.Atoi(parts[len(parts)-1])
	if err != nil {
		return false
	}
	return background >= 8
}

func isTerminal(out io.Writer) bool {
	file, ok := out.(*os.File)
	if !ok {
		return false
	}
	info, err := file.Stat()
	if err != nil {
		return false
	}
	return info.Mode()&os.ModeCharDevice != 0
}

func (l *Logger) With(name string) *Logger {
	derived := *l
	derived.name = name
	return &derived
}

func (l *Logger) Debugf(format string, args ...any) {
	l.logf(Debug, format, args...)
}

func (l *Logger) Infof(format string, args ...any) {
	l.logf(Info, format, args...)
}

func (l *Logger) Warningf(format string, args ...any) {
	l.logf(Warning, format, args...)
}

func (l *Logger) Errorf(format string, args ...any) {
	l.logf(Error, format, args...)
}

func (l *Logger) logf(level Level, format string, args ...any) {
	if level < l.level {
		return
	}
	var line strings.Builder
	stamp := time.Now().Format("15:04:05")
	if l.color {
		line.WriteString(l.colorize(l.palette.time, stamp))
	} else {
		line.WriteString(stamp)
	}
	line.WriteString("  ")
	if l.color {
		line.WriteString(l.colorize(l.palette.levels[level], levelLabels[level]))
	} else {
		line.WriteString(levelLabels[level])
	}
	if l.name != "" {
		line.WriteString("  ")
		if l.color {
			line.WriteString(l.colorize(l.palette.name, l.name))
		} else {
			line.WriteString(l.name)
		}
	}
	line.WriteString("  ")
	fmt.Fprintf(&line, format, args...)
	line.WriteString("\n")
	l.mu.Lock()
	defer l.mu.Unlock()
	_, _ = io.WriteString(l.out, line.String())
}

func (l *Logger) colorize(code, text string) string {
	return "\x1b[38;5;" + code + "m" + text + "\x1b[0m"
}
