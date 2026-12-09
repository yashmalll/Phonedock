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
