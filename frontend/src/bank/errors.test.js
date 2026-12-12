// Çalıştırma: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ApiError } from '../services/apiClient.js';
import { errorMessage } from './errors.js';

test('bilinen kodlar kendi mesajını verir', () => {
  assert.equal(errorMessage(new ApiError(401, 'x', 'INVALID_CREDENTIALS')), 'Kullanıcı adı veya şifre hatalı.');
  assert.match(errorMessage(new ApiError(409, 'x', 'USERNAME_TAKEN')), /zaten bir hesap/);
});

test('WRONG_CODE kalan deneme sayısını söyler', () => {
  assert.equal(errorMessage(new ApiError(422, 'x', 'WRONG_CODE', { attemptsLeft: 2 })), 'Kod hatalı. 2 deneme hakkınız kaldı.');
  assert.equal(errorMessage(new ApiError(422, 'x', 'WRONG_CODE')), 'Kod hatalı.');
});

test('bilinmeyen kod ve ağ hatası genel mesaj verir', () => {
  assert.match(errorMessage(new ApiError(500, 'x', 'SOMETHING_NEW')), /Beklenmeyen/);
  assert.match(errorMessage(new ApiError(500, 'HTTP 500')), /Beklenmeyen/);
  assert.match(errorMessage(new TypeError('Failed to fetch')), /Sunucuya ulaşılamadı/);
});
