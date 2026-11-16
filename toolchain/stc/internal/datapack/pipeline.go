package datapack

import "fmt"

type Pass interface {
	Name() string
	Apply(pack *Pack) error
}

type Pipeline struct {
	passes []Pass
}

func NewPipeline(passes ...Pass) *Pipeline {
	return &Pipeline{passes: passes}
}

func (p *Pipeline) Run(pack *Pack) error {
	for _, pass := range p.passes {
		if err := pass.Apply(pack); err != nil {
			return fmt.Errorf("%s pass: %w", pass.Name(), err)
		}
	}
	return nil
}
