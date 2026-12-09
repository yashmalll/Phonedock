package main

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

type stats struct {
	Host   string `json:"host"`
	CPU    int    `json:"cpu"`
	Memory int    `json:"memory"`
}

type sampler struct {
	sync.Mutex
	total, idle uint64
	last        time.Time
	cached      stats
}

func (s *sampler) read() (stats, error) {
	s.Lock()
	defer s.Unlock()
	if time.Since(s.last) < time.Second {
		return s.cached, nil
	}
	cpu, err := os.ReadFile("/proc/stat")
	if err != nil {
		return stats{}, err
	}
	line, _, _ := strings.Cut(string(cpu), "\n")
	fields := strings.Fields(line)
	if len(fields) < 9 || fields[0] != "cpu" {
		return stats{}, fmt.Errorf("invalid /proc/stat")
	}
	var total, idle uint64
	for i, field := range fields[1:9] {
		value, err := strconv.ParseUint(field, 10, 64)
		if err != nil {
			return stats{}, err
		}
		total += value
		if i == 3 || i == 4 {
			idle += value
		}
	}
	mem, err := os.ReadFile("/proc/meminfo")
	if err != nil {
		return stats{}, err
	}
	var capacity, available int64
	for _, line := range strings.Split(string(mem), "\n") {
		f := strings.Fields(line)
		if len(f) < 2 {
			continue
		}
		switch f[0] {
		case "MemTotal:":
			capacity, err = strconv.ParseInt(f[1], 10, 64)
		case "MemAvailable:":
			available, err = strconv.ParseInt(f[1], 10, 64)
		default:
			continue
		}
		if err != nil {
			return stats{}, err
		}
	}
	if capacity <= 0 || available > capacity {
		return stats{}, fmt.Errorf("invalid /proc/meminfo")
	}
	host, _ := os.Hostname()
	s.cached = stats{Host: host, CPU: -1, Memory: int((capacity - available) * 100 / capacity)}
	if s.total > 0 && total > s.total && idle >= s.idle && idle-s.idle <= total-s.total {
		s.cached.CPU = int(100 * (total - s.total - (idle - s.idle)) / (total - s.total))
	}
	s.total, s.idle, s.last = total, idle, time.Now()
	return s.cached, nil
}
