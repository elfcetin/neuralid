import { useSyncExternalStore } from 'react';
import { MIN_WINDOW } from './mouse';

function subscribe(callback) {
  window.addEventListener('resize', callback);
  return () => window.removeEventListener('resize', callback);
}

const fits = () => window.innerWidth >= MIN_WINDOW.width && window.innerHeight >= MIN_WINDOW.height;

// Pencere fare testinin sabit boyutlu alanını alıyor mu; pencere büyütülünce kendiliğinden güncellenir
export function useWindowFits() {
  return useSyncExternalStore(subscribe, fits, () => true);
}
