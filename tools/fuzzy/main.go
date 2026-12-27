// Références pour FuzzyTest : les envies calculées par go-fuzzy sur des
// entrées tirées au sort (graine fixe).
package main

import (
	"encoding/json"
	"math/rand"
	"os"
	"sort"

	"github.com/bornholm/go-fuzzy"
	"github.com/bornholm/go-fuzzy/dsl"
)

func main() {
	src, err := os.ReadFile(os.Args[1])
	if err != nil {
		panic(err)
	}
	res, err := dsl.ParseRulesAndVariables(string(src))
	if err != nil {
		panic(err)
	}
	e := fuzzy.NewEngine(fuzzy.Centroid(60)).Variables(res.Variables...).Rules(res.Rules...)
	outs := map[string]bool{}
	for _, r := range res.Rules {
		outs[r.Conclusion().Variable()] = true
	}
	var ins []string
	for _, v := range res.Variables {
		if !outs[v.Name()] {
			ins = append(ins, v.Name())
		}
	}
	sort.Strings(ins)
	rng := rand.New(rand.NewSource(1))
	enc := json.NewEncoder(os.Stdout)
	for i := 0; i < 200; i++ {
		in := fuzzy.Values{}
		for _, n := range ins {
			in[n] = float64(rng.Intn(101)) / 100
			if n == "night" {
				in[n] = float64(rng.Intn(2))
			}
		}
		r, err := e.Infer(in)
		if err != nil {
			panic(err)
		}
		out := map[string]float64{}
		for o := range outs {
			if out[o], err = e.Defuzzify(o, r); err != nil {
				panic(err)
			}
		}
		enc.Encode(map[string]any{"in": in, "out": out})
	}
}
