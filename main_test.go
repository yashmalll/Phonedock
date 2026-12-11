package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func postCode(a *agent, code string) *httptest.ResponseRecorder {
	w := httptest.NewRecorder()
	r := httptest.NewRequest("POST", "/api/pair", strings.NewReader(`{"code":"`+code+`"}`))
	a.lan().ServeHTTP(w, r)
	return w
}

func TestPairing(t *testing.T) {
	a := &agent{token: strings.Repeat("a", 64)}
	code, err := a.pairingCode()
	if err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 5; i++ {
		if postCode(a, "wrong").Code != 401 {
			t.Fatal("bad code accepted")
		}
	}
	if postCode(a, code).Code != 429 {
		t.Fatal("rate limit missing")
	}
	a.retryAfter = time.Now().Add(-time.Second)
	a.expires = time.Now().Add(-time.Second)
	if postCode(a, code).Code != 401 {
		t.Fatal("expired code accepted")
	}
	code, err = a.pairingCode()
	if err != nil {
		t.Fatal(err)
	}
	w := postCode(a, code)
	if w.Code != 200 {
		t.Fatal(w.Code)
	}
	cookies := w.Result().Cookies()
	if len(cookies) != 1 || !cookies[0].Secure || !cookies[0].HttpOnly {
		t.Fatal("missing secure cookie")
	}
	var body map[string]string
	if err = json.Unmarshal(w.Body.Bytes(), &body); err != nil || body["token"] != a.token {
		t.Fatal("invalid native credential")
	}
	if postCode(a, code).Code != 401 {
		t.Fatal("replayed code accepted")
	}
	for _, auth := range []string{"none", "native", "browser"} {
		r := httptest.NewRequest("GET", "/api/state", nil)
		if auth == "native" {
			r.Header.Set("Authorization", "Bearer "+body["token"])
		}
		if auth == "browser" {
			r.AddCookie(cookies[0])
		}
		w = httptest.NewRecorder()
		a.lan().ServeHTTP(w, r)
		want := http.StatusOK
		if auth == "none" {
			want = 401
		}
		if w.Code != want {
			t.Errorf("%s: %d", auth, w.Code)
		}
	}
}

func TestSetupIsolation(t *testing.T) {
	a := &agent{base: "https://192.0.2.1:8765"}
	for _, tc := range []struct {
		route, host string
		setup       bool
		status      int
	}{
		{"/", "attacker.example", true, 403},
		{"/qr.png", "127.0.0.1:9000", false, 404},
		{"/", "127.0.0.1:9000", true, 200},
	} {
		r := httptest.NewRequest("GET", tc.route, nil)
		r.Host = tc.host
		w := httptest.NewRecorder()
		h := a.lan()
		if tc.setup {
			h = a.setup("127.0.0.1:9000", nil)
		}
		h.ServeHTTP(w, r)
		if w.Code != tc.status {
			t.Errorf("%s %s: %d", tc.host, tc.route, w.Code)
		}
	}
}

func TestTilesAPI(t *testing.T) {
	dir := t.TempDir()
	a := &agent{token: strings.Repeat("b", 64), configDir: dir, tiles: defaultDashboardConfig()}
	h := a.setup("127.0.0.1:9000", nil)

	payload := `{"clock24h":false,"showDial":false,"pages":[{"id":"p1","name":"  Основная  ","tiles":[{"id":"temp","label":"  GPU  ","color":"#FF00AA","enabled":true,"x":20,"y":10,"w":4,"h":3},{"id":"unknown","label":"x","color":"#000000","enabled":true,"x":0,"y":0,"w":2,"h":2}]},{"id":"p2","name":"Сеть","tiles":[{"id":"net","label":"","color":"bad","enabled":true,"x":0,"y":0,"w":6,"h":3}]}]}`
	r := httptest.NewRequest("POST", "/api/tiles", strings.NewReader(payload))
	r.Host = "127.0.0.1:9000"
	r.Header.Set("Origin", "http://127.0.0.1:9000")
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	if w.Code != 200 {
		t.Fatalf("POST /api/tiles status %d: %s", w.Code, w.Body.String())
	}

	var saved DashboardConfig
	if err := json.Unmarshal(w.Body.Bytes(), &saved); err != nil {
		t.Fatal(err)
	}
	if saved.Clock24h || saved.ShowDial {
		t.Fatalf("expected clock flags false: %+v", saved)
	}
	if len(saved.Pages) != 2 || saved.Pages[0].Name != "Основная" || len(saved.Pages[0].Tiles) != 1 {
		t.Fatalf("unexpected pages: %+v", saved.Pages)
	}
	if saved.Pages[0].Tiles[0].ID != "temp" || saved.Pages[0].Tiles[0].Label != "GPU" || saved.Pages[0].Tiles[0].Color != "#ff00aa" || saved.Pages[0].Tiles[0].X != 8 || saved.Pages[0].Tiles[0].Y != 3 {
		t.Fatalf("unexpected first tile: %+v", saved.Pages[0].Tiles[0])
	}
	if saved.Pages[1].Tiles[0].ID != "net" || saved.Pages[1].Tiles[0].Label != "Сеть" || saved.Pages[1].Tiles[0].Color != "#d4b5ff" || saved.Pages[1].Tiles[0].W != 6 {
		t.Fatalf("unexpected second page tile: %+v", saved.Pages[1].Tiles[0])
	}

	reloaded, err := loadDashboardConfig(dir)
	if err != nil {
		t.Fatal(err)
	}
	if len(reloaded.Pages) != 2 || reloaded.Pages[0].Tiles[0].ID != "temp" || reloaded.Clock24h {
		t.Fatalf("persisted config mismatch: %+v", reloaded)
	}

	rState := httptest.NewRequest("GET", "/api/state", nil)
	rState.Header.Set("Authorization", "Bearer "+a.token)
	wState := httptest.NewRecorder()
	a.lan().ServeHTTP(wState, rState)
	if wState.Code != 200 {
		t.Fatalf("GET /api/state status %d", wState.Code)
	}
	var st stats
	if err := json.Unmarshal(wState.Body.Bytes(), &st); err != nil || st.Config == nil || len(st.Config.Pages) != 2 {
		t.Fatalf("state missing updated config: %+v", st)
	}
}
