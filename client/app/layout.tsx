import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import "./globals.css";

const geistSans = Geist({ variable: "--font-geist-sans", subsets: ["latin"] });
const geistMono = Geist_Mono({ variable: "--font-geist-mono", subsets: ["latin"] });

export const metadata: Metadata = {
  title: "Relay — File Sync",
  description: "Upload file theo từng phần, ổn định ngay cả khi mạng chập chờn.",
  icons: { icon: "/favicon.svg", shortcut: "/favicon.svg" },
  openGraph: {
    title: "Relay — File Sync",
    description: "File của bạn. Luôn ở đúng nơi.",
    images: [{ url: "/og.png", width: 1200, height: 630, alt: "Relay file sync" }],
  },
  twitter: {
    card: "summary_large_image",
    title: "Relay — File Sync",
    description: "File của bạn. Luôn ở đúng nơi.",
    images: ["/og.png"],
  },
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="vi">
      <body className={`${geistSans.variable} ${geistMono.variable}`}>{children}</body>
    </html>
  );
}
