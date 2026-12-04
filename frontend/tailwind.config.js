/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        bg: 'rgb(var(--gs-bg) / <alpha-value>)',
        card: 'rgb(var(--gs-card) / <alpha-value>)',
        card2: 'rgb(var(--gs-card2) / <alpha-value>)',
        onprimary: 'rgb(var(--gs-onprimary) / <alpha-value>)',
        mid: 'rgb(var(--gs-mid) / <alpha-value>)',
        ink: 'rgb(var(--gs-ink) / <alpha-value>)',
        ink2: 'rgb(var(--gs-ink2) / <alpha-value>)',
        line: 'rgb(var(--gs-line) / <alpha-value>)',
        primary: 'rgb(var(--gs-primary) / <alpha-value>)',
        // Accentul filtrelor de pe Piete (acelasi verde ca primary).
        piata: 'rgb(var(--gs-piata) / <alpha-value>)',
        accent: 'rgb(var(--gs-accent) / <alpha-value>)',
        win: 'rgb(var(--gs-win) / <alpha-value>)',
        draw: 'rgb(var(--gs-draw) / <alpha-value>)',
      },
      borderRadius: {
        // Radius de brand (design system GolStat): carduri 16, butoane 12, inputuri 14.
        card: '16px',
        btn: '12px',
        input: '14px',
      },
      boxShadow: {
        // Umbra premium subtila, non-glossy (design system GolStat).
        card: '0 1px 2px rgba(15, 23, 42, 0.05)',
        cardHover: '0 12px 36px rgba(15, 23, 42, 0.10)',
      },
      keyframes: {
        // Plutire subtila a mingii-marca (idle).
        floaty: {
          '0%, 100%': { transform: 'translateY(0)' },
          '50%': { transform: 'translateY(-3px)' },
        },
        // Aparitie subtila a continutului dupa incarcare.
        fadeIn: {
          from: { opacity: '0', transform: 'translateY(6px)' },
          to: { opacity: '1', transform: 'translateY(0)' },
        },
        // Foaia de jos de pe mobil urca din marginea ecranului.
        urcare: {
          from: { transform: 'translateY(100%)' },
          to: { transform: 'translateY(0)' },
        },
      },
      animation: {
        floaty: 'floaty 3s ease-in-out infinite',
        'fade-in': 'fadeIn 0.25s ease-out',
        urcare: 'urcare 0.28s cubic-bezier(0.32, 0.72, 0, 1)',
      },
    },
  },
  plugins: [],
};
