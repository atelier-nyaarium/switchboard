import { lexConsoleText } from "./live-console-grammar.js";

export const hasPlaceholders = (text: string): boolean =>
	lexConsoleText(text).some((part) => part.kind === "placeholder");

/** Failed placeholder marker. */
export const PLACEHOLDER_FAILED = "{?}";

/** Mark every placeholder unread. */
export const unreadText = (text: string): string =>
	lexConsoleText(text)
		.map((part) => (part.kind === "placeholder" ? PLACEHOLDER_FAILED : part.value))
		.join("");

export const unescapedText = (text: string): string =>
	lexConsoleText(text)
		.map((part) => (part.kind === "placeholder" ? text.slice(part.start, part.end) : part.value))
		.join("");
