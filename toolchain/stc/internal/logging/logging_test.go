package logging

import (
	"bytes"
	"regexp"
	"strings"
	"testing"
)

func forced(value bool) *bool {
	return &value
}

func TestFormatsTimeLevelAndName(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeNone, Level: Debug}).With("build")
	logger.Infof("wrote %s", "data.zip")
	if !regexp.MustCompile(`^\d{2}:\d{2}:\d{2}  INFO   build  wrote data\.zip\n$`).MatchString(out.String()) {
		t.Fatalf("unexpected output %q", out.String())
	}
}

func TestFormatsWithoutName(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeNone, Level: Debug})
	logger.Errorf("lint found %d errors", 2)
	if !regexp.MustCompile(`^\d{2}:\d{2}:\d{2}  ERROR  lint found 2 errors\n$`).MatchString(out.String()) {
		t.Fatalf("unexpected output %q", out.String())
	}
}

func TestColorizesTheme(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeDark, Level: Debug, Color: forced(true)}).With("watch")
	logger.Warningf("build finished")
	value := out.String()
	for _, expected := range []string{
		"\x1b[38;5;240m",
		"\x1b[38;5;214mWARN \x1b[0m",
		"\x1b[38;5;109mwatch\x1b[0m",
	} {
		if !strings.Contains(value, expected) {
			t.Fatalf("output %q does not contain %q", value, expected)
		}
	}
}

func TestAutoColorOffForPipes(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeDark, Level: Debug})
	logger.Infof("hello")
	if strings.Contains(out.String(), "\x1b[") {
		t.Fatalf("unexpected color in %q", out.String())
	}
}

func TestThemeNoneDisablesColor(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeNone, Level: Debug, Color: forced(true)})
	logger.Infof("hello")
	if strings.Contains(out.String(), "\x1b[") {
		t.Fatalf("unexpected color in %q", out.String())
	}
}

func TestFiltersBelowLevel(t *testing.T) {
	var out bytes.Buffer
	logger := New(&out, Options{Theme: ThemeNone, Level: Info})
	logger.Debugf("hidden")
	logger.Infof("shown")
	if strings.Contains(out.String(), "hidden") {
		t.Fatalf("debug message was written: %q", out.String())
	}
	if !strings.Contains(out.String(), "shown") {
		t.Fatalf("info message was not written: %q", out.String())
	}
}

func TestWithDoesNotMutateSource(t *testing.T) {
	var out bytes.Buffer
	base := New(&out, Options{Theme: ThemeNone, Level: Debug})
	named := base.With("build")
	base.Infof("plain")
	named.Infof("named")
	lines := strings.Split(strings.TrimSpace(out.String()), "\n")
	if len(lines) != 2 {
		t.Fatalf("unexpected output %q", out.String())
	}
	if strings.Contains(lines[0], "build") || !strings.Contains(lines[1], "build") {
		t.Fatalf("unexpected output %q", out.String())
	}
}

func TestParseTheme(t *testing.T) {
	for _, value := range []string{"auto", "dark", "light", "none"} {
		theme, ok := ParseTheme(value)
		if !ok || string(theme) != value {
			t.Fatalf("ParseTheme(%q) = %q, %v", value, theme, ok)
		}
	}
	if _, ok := ParseTheme("solarized"); ok {
		t.Fatal("expected an unknown theme to be rejected")
	}
}
