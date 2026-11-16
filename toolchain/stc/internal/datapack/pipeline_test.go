package datapack

import (
	"errors"
	"strings"
	"testing"
)

type recordingPass struct {
	name  string
	calls *[]string
}

func (p recordingPass) Name() string {
	return p.name
}

func (p recordingPass) Apply(*Pack) error {
	*p.calls = append(*p.calls, p.name)
	return nil
}

type writingPass struct{}

func (writingPass) Name() string {
	return "writer"
}

func (writingPass) Apply(pack *Pack) error {
	return pack.Write("demo/generated.txt", []byte("value"))
}

type readingPass struct {
	content *string
}

func (readingPass) Name() string {
	return "reader"
}

func (p readingPass) Apply(pack *Pack) error {
	content, err := pack.Read("demo/generated.txt")
	if err != nil {
		return err
	}
	*p.content = string(content)
	return nil
}

type failingPass struct{}

func (failingPass) Name() string {
	return "failing"
}

func (failingPass) Apply(*Pack) error {
	return errors.New("boom")
}

func TestPipelineRunsPassesInOrder(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "value"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	var calls []string
	pipeline := NewPipeline(recordingPass{"first", &calls}, recordingPass{"second", &calls})
	if err := pipeline.Run(pack); err != nil {
		t.Fatal(err)
	}
	if len(calls) != 2 || calls[0] != "first" || calls[1] != "second" {
		t.Fatalf("unexpected call order %v", calls)
	}
}

func TestPipelineExposesEarlierWrites(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "value"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	var content string
	pipeline := NewPipeline(writingPass{}, readingPass{&content})
	if err := pipeline.Run(pack); err != nil {
		t.Fatal(err)
	}
	if content != "value" {
		t.Fatalf("unexpected content %q", content)
	}
}

func TestPipelineWrapsPassErrors(t *testing.T) {
	dir := createPack(t, map[string]string{"demo/file.txt": "value"})
	pack, err := Load(dir)
	if err != nil {
		t.Fatal(err)
	}
	err = NewPipeline(failingPass{}).Run(pack)
	if err == nil {
		t.Fatal("expected an error")
	}
	if !strings.Contains(err.Error(), "failing pass: boom") {
		t.Fatalf("unexpected error %q", err)
	}
}
