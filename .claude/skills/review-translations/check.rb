SOURCE_STRINGS = "app/src/main/res/values/strings.xml"
LOCALE_FILE = %r{app/src/main/res/values-([^/]+)/strings\.xml$}
FASTLANE_FILE = %r{fastlane/metadata/android/([^/]+)/(.+)$}
STRING = /<string name="([^"]+)"([^>]*)>(.*)<\/string>/
PLURALS_OPEN = /<plurals name="([^"]+)"/
PLURALS_BLOCK = /<plurals name="([^"]+)"[^>]*>(.*?)<\/plurals>/m
ITEM = /<item quantity="([^"]+)">(.*)<\/item>/
PLACEHOLDER = /(?u)%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])/
TAG = /<\/?([a-zA-Z]+)[^>]*>/
URL = /(?u)(?:https?:\/\/|www\.)\S+|[\w.+-]+@[\w-]+\.[\w.]+|\b[\w-]+\.(?:com|org|net|io|app|ru|cn|xyz|me|ly)\b/i
INVISIBLE = /[\u00AD\u200B-\u200F\u202A-\u202E\u2060-\u2069\uFEFF]/
UNESCAPED_APOSTROPHE = /(?<!\\)'/
COMPACT_SCRIPTS = %w[ja zh ko].freeze
BRANDS = ["Capy Reader", "Feedbin", "FreshRSS", "Miniflux", "Google Reader", "OPML", "RSS", "E Ink"].freeze

def main
  source, untranslatable = read_source
  changes, fastlane = parse_diff($stdin.read.force_encoding("UTF-8").each_line(chomp: true))
  flagged_total = 0

  changes.keys.sort.each do |locale|
    entries = changes[locale]
    puts "## #{locale} (#{entries.size} changed)\n\n"
    entries.keys.sort.each do |key|
      entry = entries[key]
      english, flags = flags_for(locale, key, entry["new"], source, untranslatable)
      flagged_total += 1 unless flags.empty?
      puts "#{flags.empty? ? " " : "!"} #{key}"
      puts "    en:  #{english || "None"}"
      puts "    old: #{entry["old"]}" if entry.key?("old")
      puts "    new: #{entry["new"] || "None"}"
      puts "    flags: #{flags.join("; ")}" unless flags.empty?
    end
    puts
  end

  fastlane.keys.sort.each do |path|
    puts "## #{path}\n\n"
    body = fastlane[path].join("\n")
    puts body
    links = body.scan(URL)
    puts "\n! links: #{links.uniq.sort}" unless links.empty?
    puts "\n! invisible/bidi chars present" if body.match?(INVISIBLE)
    puts
  end

  total = changes.values.sum(&:size)
  puts "-- #{total} strings across #{changes.size} locales, #{flagged_total} flagged; #{fastlane.size} fastlane files"
end

def read_source
  text = File.read(SOURCE_STRINGS, encoding: "UTF-8")
  strings = {}
  untranslatable = []
  text.scan(STRING).each do |name, attrs, value|
    strings[name] = value
    untranslatable << name if attrs.include?('translatable="false"')
  end
  text.scan(PLURALS_BLOCK).each do |name, body|
    body.scan(ITEM).each { |quantity, value| strings["#{name}##{quantity}"] = value }
    strings["#{name}#other"] ||= strings.fetch("#{name}#one", "")
  end
  [strings, untranslatable]
end

def parse_diff(lines)
  changes = Hash.new { |hash, locale| hash[locale] = {} }
  fastlane = Hash.new { |hash, path| hash[path] = [] }
  path = nil
  plural = nil

  lines.each do |line|
    if line.start_with?("diff --git")
      path = line.split(" b/", 2).last.strip
      plural = nil
      next
    end
    next if line.start_with?("+++", "---", "@@", "index ")

    sign = line[0]
    body = line[1..]
    next unless ["+", "-", " "].include?(sign)

    if sign == "+" && FASTLANE_FILE.match?(path.to_s)
      fastlane[path] << body
      next
    end
    locale_match = LOCALE_FILE.match(path.to_s)
    next unless locale_match

    locale = locale_match[1]
    if (opened = PLURALS_OPEN.match(body))
      plural = opened[1]
    end
    key = nil
    value = nil
    if (match = STRING.match(body))
      key, value = match[1], match[3]
    elsif plural && (match = ITEM.match(body))
      key, value = "#{plural}##{match[1]}", match[2]
    end
    plural = nil if body.include?("</plurals>")
    next if key.nil? || sign == " "

    entry = changes[locale][key] ||= {}
    entry[sign == "+" ? "new" : "old"] = value
  end

  [changes, fastlane]
end

def flags_for(locale, key, new, source, untranslatable)
  base = key.split("#").first
  english = source[key]
  english = source["#{base}#other"] if english.nil? || english.empty?
  flags = []
  flags << "translatable=false in source" if untranslatable.include?(base)
  if english.nil?
    flags << "key not in English source"
    return [english, flags]
  end
  if new.nil?
    flags << "removed"
    return [english, flags]
  end

  english_placeholders = placeholders(english)
  new_placeholders = placeholders(new)
  if new_placeholders != english_placeholders
    flags << "placeholders #{english_placeholders} -> #{new_placeholders}"
  end
  flags << "markup differs" if new.scan(TAG).flatten.sort != english.scan(TAG).flatten.sort
  added_links = new.scan(URL).uniq - english.scan(URL)
  flags << "new link/domain #{added_links.sort}" unless added_links.empty?
  if new.match?(INVISIBLE)
    flags << "invisible/bidi chars " + new.scan(INVISIBLE).map { |char| format("U+%04X", char.ord) }.join(",")
  end
  if new.match?(UNESCAPED_APOSTROPHE) && !(new.start_with?('"') && new.end_with?('"'))
    flags << "unescaped apostrophe"
  end
  missing_brands = BRANDS.select { |brand| english.include?(brand) && !new.include?(brand) }
  flags << "brand missing #{missing_brands}" unless missing_brands.empty?
  flags << "same as English" if new.strip == english.strip && !BRANDS.include?(english.strip)
  ratio = new.length.to_f / english.length
  if !locale.start_with?(*COMPACT_SCRIPTS) && english.length >= 8 && !ratio.between?(0.3, 3.0)
    flags << format("length x%.1f", ratio)
  end
  [english, flags]
end

def placeholders(value)
  position = 0
  value.scan(PLACEHOLDER).filter_map do |index, kind|
    next if kind == "%"

    if index.nil?
      position += 1
      index = position.to_s
    end
    "%#{index}$#{kind}"
  end.tally
end

main if __FILE__ == $PROGRAM_NAME
