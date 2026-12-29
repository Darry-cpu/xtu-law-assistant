import type { XtuDesktopApi } from '../electron/preload';

declare global {
  interface Window {
    xtuDesktop: XtuDesktopApi;
  }
}

export {};
