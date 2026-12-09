package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/hex"
	"encoding/json"
	"errors"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"time"
)

type identity struct {
	PrivateKey []byte
	Token      string
}

func loadIdentity(dir string) (identity, error) {
	var id identity
	path := filepath.Join(dir, "identity.json")
	raw, err := os.ReadFile(path)
	if err == nil {
		err = json.Unmarshal(raw, &id)
		if len(id.Token) != 64 || len(id.PrivateKey) == 0 {
			return id, errors.New("invalid PhoneDock identity")
		}
		return id, err
	}
	if !errors.Is(err, os.ErrNotExist) {
		return id, err
	}
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return id, err
	}
	id.PrivateKey, err = x509.MarshalECPrivateKey(key)
	if err != nil {
		return id, err
	}
	token := make([]byte, 32)
	if _, err = rand.Read(token); err != nil {
		return id, err
	}
	id.Token = hex.EncodeToString(token)
	if err = os.MkdirAll(dir, 0700); err != nil {
		return id, err
	}
	tmp, err := os.CreateTemp(dir, ".identity-")
	if err != nil {
		return id, err
	}
	defer os.Remove(tmp.Name())
	err = json.NewEncoder(tmp).Encode(id)
	closeErr := tmp.Close()
	if err != nil {
		return id, err
	}
	if closeErr != nil {
		return id, closeErr
	}
	if err = os.Link(tmp.Name(), path); errors.Is(err, os.ErrExist) {
		return loadIdentity(dir)
	}
	return id, err
}

func certificate(id identity, ip net.IP, dir string) (tls.Certificate, string, string, error) {
	key, err := x509.ParseECPrivateKey(id.PrivateKey)
	if err != nil {
		return tls.Certificate{}, "", "", err
	}
	der, err := leafDER(key, ip, dir)
	if err != nil {
		return tls.Certificate{}, "", "", err
	}
	cert, err := x509.ParseCertificate(der)
	if err != nil {
		return tls.Certificate{}, "", "", err
	}
	pin := sha256.Sum256(cert.RawSubjectPublicKeyInfo)
	fingerprint := sha256.Sum256(der)
	return tls.Certificate{Certificate: [][]byte{der}, PrivateKey: key}, hex.EncodeToString(pin[:]), hex.EncodeToString(fingerprint[:]), nil
}

func leafDER(key *ecdsa.PrivateKey, ip net.IP, dir string) ([]byte, error) {
	path := filepath.Join(dir, "server-"+ip.String()+".der")
	if data, err := os.ReadFile(path); err == nil {
		if cert, err := x509.ParseCertificate(data); err == nil && key.PublicKey.Equal(cert.PublicKey) &&
			cert.VerifyHostname(ip.String()) == nil && time.Now().After(cert.NotBefore) && time.Until(cert.NotAfter) > 24*time.Hour {
			return data, nil
		}
	} else if !errors.Is(err, os.ErrNotExist) {
		return nil, err
	}
	serial, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 128))
	if err != nil {
		return nil, err
	}
	template := &x509.Certificate{SerialNumber: serial, Subject: pkix.Name{CommonName: "PhoneDock"},
		NotBefore: time.Now().Add(-time.Hour), NotAfter: time.Now().AddDate(1, 0, 0), IPAddresses: []net.IP{ip},
		KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
	der, err := x509.CreateCertificate(rand.Reader, template, template, &key.PublicKey, key)
	if err != nil {
		return nil, err
	}
	tmp, err := os.CreateTemp(dir, ".cert-")
	if err != nil {
		return nil, err
	}
	defer os.Remove(tmp.Name())
	_, err = tmp.Write(der)
	closeErr := tmp.Close()
	if err != nil {
		return nil, err
	}
	if closeErr != nil {
		return nil, closeErr
	}
	return der, os.Rename(tmp.Name(), path)
}
