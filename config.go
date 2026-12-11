package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"unicode/utf8"
)

const (
	gridCols = 12
	gridRows = 6
)

type TileConfig struct {
	ID      string `json:"id"`
	Label   string `json:"label"`
	Color   string `json:"color"`
	Enabled bool   `json:"enabled"`
	X       int    `json:"x"`
	Y       int    `json:"y"`
	W       int    `json:"w"`
	H       int    `json:"h"`
}

type PageConfig struct {
	ID    string       `json:"id"`
	Name  string       `json:"name"`
	Tiles []TileConfig `json:"tiles"`
}

type DashboardConfig struct {
	Clock24h bool         `json:"clock24h"`
	ShowDial bool         `json:"showDial"`
	Pages    []PageConfig `json:"pages"`
	Tiles    []TileConfig `json:"tiles,omitempty"` // legacy single-page format
}

var hexColorPattern = regexp.MustCompile(`^#[0-9a-fA-F]{6}$`)

func tileCatalog() map[string]TileConfig {
	return map[string]TileConfig{
		"clock":  {ID: "clock", Label: "Часы", Color: "#e6f4d0", Enabled: true, X: 0, Y: 0, W: 5, H: 6},
		"cpu":    {ID: "cpu", Label: "Процессор", Color: "#a4edbd", Enabled: true, X: 5, Y: 0, W: 7, H: 3},
		"memory": {ID: "memory", Label: "Память", Color: "#f4c996", Enabled: true, X: 5, Y: 3, W: 7, H: 3},
		"swap":   {ID: "swap", Label: "Подкачка", Color: "#f0a6ca", Enabled: true, X: 8, Y: 0, W: 4, H: 3},
		"disk":   {ID: "disk", Label: "Диск", Color: "#8cc8ff", Enabled: true, X: 0, Y: 0, W: 4, H: 3},
		"temp":   {ID: "temp", Label: "Температура", Color: "#f29ca3", Enabled: true, X: 4, Y: 0, W: 4, H: 3},
		"net":    {ID: "net", Label: "Сеть", Color: "#d4b5ff", Enabled: true, X: 8, Y: 0, W: 4, H: 3},
		"uptime": {ID: "uptime", Label: "Аптайм", Color: "#eef6eb", Enabled: true, X: 0, Y: 3, W: 4, H: 2},
	}
}

func defaultDashboardConfig() DashboardConfig {
	cat := tileCatalog()
	return DashboardConfig{
		Clock24h: true,
		ShowDial: true,
		Pages: []PageConfig{
			{
				ID:    "page-1",
				Name:  "Главная",
				Tiles: []TileConfig{cat["clock"], cat["cpu"], cat["memory"]},
			},
		},
	}
}

func clampInt(v, min, max int) int {
	if v < min {
		return min
	}
	if v > max {
		return max
	}
	return v
}

func trimRunes(s string, max int) string {
	s = strings.TrimSpace(s)
	if utf8.RuneCountInString(s) > max {
		r := []rune(s)
		return string(r[:max])
	}
	return s
}

func normalizeTiles(in []TileConfig, keepDisabled bool) []TileConfig {
	cat := tileCatalog()
	out := make([]TileConfig, 0, len(in))
	hasClock := false
	for _, t := range in {
		if len(out) >= 24 {
			break
		}
		def, ok := cat[t.ID]
		if !ok {
			continue
		}
		if !keepDisabled && !t.Enabled {
			continue
		}
		if t.ID == "clock" {
			if hasClock {
				continue
			}
			hasClock = true
		}
		label := trimRunes(t.Label, 24)
		if label == "" {
			label = def.Label
		}
		color := strings.ToLower(strings.TrimSpace(t.Color))
		if !hexColorPattern.MatchString(color) {
			color = def.Color
		}
		w, h, x, y := t.W, t.H, t.X, t.Y
		if w <= 0 || h <= 0 {
			x, y, w, h = def.X, def.Y, def.W, def.H
		}
		w = clampInt(w, 1, gridCols)
		h = clampInt(h, 1, gridRows)
		x = clampInt(x, 0, gridCols-w)
		y = clampInt(y, 0, gridRows-h)
		out = append(out, TileConfig{
			ID:      t.ID,
			Label:   label,
			Color:   color,
			Enabled: true,
			X:       x,
			Y:       y,
			W:       w,
			H:       h,
		})
	}
	return out
}

func normalizeDashboardConfig(in DashboardConfig) DashboardConfig {
	out := DashboardConfig{
		Clock24h: in.Clock24h,
		ShowDial: in.ShowDial,
	}
	pages := in.Pages
	if len(pages) == 0 && len(in.Tiles) > 0 {
		pages = []PageConfig{{ID: "page-1", Name: "Главная", Tiles: normalizeTiles(in.Tiles, false)}}
	}
	for i, p := range pages {
		if len(out.Pages) >= 10 {
			break
		}
		id := trimRunes(p.ID, 24)
		if id == "" {
			id = fmt.Sprintf("page-%d", i+1)
		}
		name := trimRunes(p.Name, 20)
		if name == "" {
			name = fmt.Sprintf("Страница %d", i+1)
		}
		out.Pages = append(out.Pages, PageConfig{
			ID:    id,
			Name:  name,
			Tiles: normalizeTiles(p.Tiles, true),
		})
	}
	if len(out.Pages) == 0 {
		return defaultDashboardConfig()
	}
	return out
}

func loadDashboardConfig(dir string) (DashboardConfig, error) {
	path := filepath.Join(dir, "tiles.json")
	raw, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		return defaultDashboardConfig(), nil
	}
	if err != nil {
		return defaultDashboardConfig(), err
	}
	var cfg DashboardConfig
	if err := json.Unmarshal(raw, &cfg); err != nil {
		return defaultDashboardConfig(), err
	}
	return normalizeDashboardConfig(cfg), nil
}

func saveDashboardConfig(dir string, cfg DashboardConfig) (DashboardConfig, error) {
	normalized := normalizeDashboardConfig(cfg)
	if err := os.MkdirAll(dir, 0700); err != nil {
		return normalized, err
	}
	tmp, err := os.CreateTemp(dir, ".tiles-")
	if err != nil {
		return normalized, err
	}
	defer os.Remove(tmp.Name())
	enc := json.NewEncoder(tmp)
	enc.SetIndent("", "  ")
	err = enc.Encode(normalized)
	closeErr := tmp.Close()
	if err != nil {
		return normalized, err
	}
	if closeErr != nil {
		return normalized, closeErr
	}
	return normalized, os.Rename(tmp.Name(), filepath.Join(dir, "tiles.json"))
}
