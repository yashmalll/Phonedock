package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"
)

type stats struct {
	Host   string           `json:"host"`
	CPU    int              `json:"cpu"`
	Memory int              `json:"memory"`
	Swap   int              `json:"swap"`
	Disk   int              `json:"disk"`
	Temp   int              `json:"temp"`
	Net    int              `json:"net"`
	Uptime int64            `json:"uptime"`
	Config *DashboardConfig `json:"config,omitempty"`
}

type sampler struct {
	sync.Mutex
	total, idle uint64
	netBytes    uint64
	hasNet      bool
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
	var swapTotal, swapFree int64 = -1, -1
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
		case "SwapTotal:":
			swapTotal, err = strconv.ParseInt(f[1], 10, 64)
		case "SwapFree:":
			swapFree, err = strconv.ParseInt(f[1], 10, 64)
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
	now := time.Now()
	host, _ := os.Hostname()
	next := stats{
		Host:   host,
		CPU:    -1,
		Memory: int((capacity - available) * 100 / capacity),
		Swap:   -1,
		Disk:   readDiskUsage("/"),
		Temp:   readTemperature(),
		Net:    -1,
		Uptime: readUptime(),
	}
	if swapTotal > 0 && swapFree >= 0 && swapFree <= swapTotal {
		next.Swap = int((swapTotal - swapFree) * 100 / swapTotal)
	}
	if s.total > 0 && total > s.total && idle >= s.idle && idle-s.idle <= total-s.total {
		next.CPU = int(100 * (total - s.total - (idle - s.idle)) / (total - s.total))
	}
	if totalNet, ok := readNetBytes(); ok {
		if s.hasNet && !s.last.IsZero() && totalNet >= s.netBytes {
			elapsed := now.Sub(s.last).Seconds()
			if elapsed > 0 {
				next.Net = int(float64(totalNet-s.netBytes) / elapsed / 1024)
			}
		}
		s.netBytes = totalNet
		s.hasNet = true
	}
	s.cached = next
	s.total, s.idle, s.last = total, idle, now
	return s.cached, nil
}

func readDiskUsage(path string) int {
	var fs syscall.Statfs_t
	if err := syscall.Statfs(path, &fs); err != nil || fs.Blocks == 0 {
		return -1
	}
	used := fs.Blocks - fs.Bfree
	total := used + fs.Bavail
	if total == 0 {
		return -1
	}
	return int(used * 100 / total)
}

func readTemperature() int {
	zones, _ := filepath.Glob("/sys/class/thermal/thermal_zone*/temp")
	best := -1
	for _, p := range zones {
		raw, err := os.ReadFile(p)
		if err != nil {
			continue
		}
		v, err := strconv.Atoi(strings.TrimSpace(string(raw)))
		if err != nil || v <= 0 || v >= 150000 {
			continue
		}
		c := v / 1000
		if c > best {
			best = c
		}
	}
	if best >= 0 {
		return best
	}
	hwmons, _ := filepath.Glob("/sys/class/hwmon/hwmon*/temp*_input")
	for _, p := range hwmons {
		raw, err := os.ReadFile(p)
		if err != nil {
			continue
		}
		v, err := strconv.Atoi(strings.TrimSpace(string(raw)))
		if err != nil || v <= 0 || v >= 150000 {
			continue
		}
		c := v / 1000
		if c > best {
			best = c
		}
	}
	return best
}

func readNetBytes() (uint64, bool) {
	raw, err := os.ReadFile("/proc/net/dev")
	if err != nil {
		return 0, false
	}
	var sum uint64
	var any bool
	for _, line := range strings.Split(string(raw), "\n") {
		iface, rest, ok := strings.Cut(line, ":")
		if !ok {
			continue
		}
		if strings.TrimSpace(iface) == "lo" {
			continue
		}
		fields := strings.Fields(rest)
		if len(fields) < 10 {
			continue
		}
		rx, err1 := strconv.ParseUint(fields[0], 10, 64)
		tx, err2 := strconv.ParseUint(fields[8], 10, 64)
		if err1 != nil || err2 != nil {
			continue
		}
		sum += rx + tx
		any = true
	}
	return sum, any
}

func readUptime() int64 {
	raw, err := os.ReadFile("/proc/uptime")
	if err != nil {
		return -1
	}
	fields := strings.Fields(string(raw))
	if len(fields) == 0 {
		return -1
	}
	secStr, _, _ := strings.Cut(fields[0], ".")
	sec, err := strconv.ParseInt(secStr, 10, 64)
	if err != nil || sec < 0 {
		return -1
	}
	return sec
}
