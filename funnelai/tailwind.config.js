/**
 * Antcore design tokens — shared with the public website (public/landing.html).
 * Midnight lacquer + gold leaf + ivory:
 *   bg #060b16 · navy #0d1830 · card #0f1a31 · gold #d8b46a · ivory #f4eee2
 * Existing utility classes are remapped onto this palette (slate -> midnight
 * navy/ivory scale, teal -> gold scale) so every page inherits the website
 * look without per-page rewrites. Semantic colours (emerald success, amber
 * warning, rose/red danger) keep their meaning.
 */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        ink: "#f4eee2",
        mute: "#a9b0bf",
        gold: {
          50: "#fbf6e7", 100: "#fbefcf", 200: "#f6e2ad", 300: "#f1dba4",
          400: "#e6c887", 500: "#d8b46a", 600: "#c39f52", 700: "#9c7838",
          800: "#7a5c2a", 900: "#4d3a1a", 950: "#1a1206"
        },
        slate: {
          50: "#f7f3ea", 100: "#f4eee2", 200: "#e3ddcf", 300: "#c9cdd8",
          400: "#a9b0bf", 500: "#7d8597", 600: "#4a5872", 700: "#2c3a57",
          800: "#1a2440", 900: "#101c35", 950: "#060b16"
        },
        teal: {
          50: "#fbf6e7", 100: "#fbefcf", 200: "#f1dba4", 300: "#e6c887",
          400: "#d8b46a", 500: "#b08a42", 600: "#9c7838", 700: "#7a5c2a",
          800: "#5c4518", 900: "#3d2d12", 950: "#241a08"
        }
      },
      fontFamily: {
        sans: ["Manrope", "Inter", "Segoe UI", "system-ui", "sans-serif"],
        display: ['"Cormorant Garamond"', "Georgia", "serif"]
      },
      boxShadow: {
        gold: "0 8px 28px -10px rgba(216,180,106,.55)",
        card: "0 18px 40px -24px rgba(0,0,0,.8)",
        lift: "0 14px 34px -18px rgba(0,0,0,.75)"
      },
      backgroundImage: {
        "gold-grad": "linear-gradient(135deg,#f6e2ad 0%,#d8b46a 45%,#9c7838 100%)",
        "card-grad": "linear-gradient(180deg,#0f1a31 0%,#0b1426 100%)"
      }
    }
  },
  plugins: []
};
