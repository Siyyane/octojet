package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"encoding/json"
	"os"
	"unsafe"

	"github.com/GopeedLab/gopeed/pkg/rest"
	"github.com/GopeedLab/gopeed/pkg/rest/model"
)

//export OctoStart
func OctoStart(cfg *C.char) (C.int, *C.char) {
	var startCfg model.StartConfig
	if cfg == nil {
		return 0, C.CString("cfg is nil")
	}
	if err := json.Unmarshal([]byte(C.GoString(cfg)), &startCfg); err != nil {
		return 0, C.CString("invalid cfg: " + err.Error())
	}
	startCfg.ProductionMode = true
	port, err := rest.Start(&startCfg)
	if err != nil {
		return 0, C.CString(err.Error())
	}
	return C.int(port), nil
}

//export OctoSetEnv
func OctoSetEnv(k *C.char, v *C.char) C.int {
	if k == nil {
		return -1
	}
	val := ""
	if v != nil {
		val = C.GoString(v)
	}
	if err := os.Setenv(C.GoString(k), val); err != nil {
		return -2
	}
	return 0
}

//export OctoStop
func OctoStop() {
	rest.Stop()
}

//export OctoFree
func OctoFree(p *C.char) {
	if p != nil {
		C.free(unsafe.Pointer(p))
	}
}

func main() {}
