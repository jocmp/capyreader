# Usage: ruby .claude/skills/create-extractor/scaffold.rb <article-url>
#
# Saves the page as a fixture, registers an empty extractor, and writes the seven standard tests.
# Nothing is written unless the page downloads.

require "fileutils"
require "net/http"
require "uri"

ROOT = File.expand_path("../../..", __dir__)
MAIN = File.join(ROOT, "mercuryparser/src/main/kotlin/com/jocmp/mercury/extractors/custom")
TEST = File.join(ROOT, "mercuryparser/src/test/kotlin/com/jocmp/mercury/extractors/custom")
FIXTURES = File.join(ROOT, "mercuryparser/src/test/resources/fixtures")
REGISTRY = File.join(MAIN, "AllExtractors.kt")
PACKAGE = "com.jocmp.mercury.extractors.custom"
KEYWORDS = %w[
  as break class continue do else false for fun if in interface is null object package return
  super this throw true try typealias typeof val var when while
].freeze
GITIGNORED = %w[build vendor tmp].freeze
HEADERS = {
  "User-Agent" => "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36",
  "Accept" => "text/html,application/xhtml+xml",
  "Accept-Language" => "en-US,en;q=0.9"
}.freeze
MAX_REDIRECTS = 5

def main
  url = parse_url(ARGV[0])
  check_unregistered(url.host)
  html, final_url = fetch(url)
  check_unregistered(final_url.host)

  site = Site.new(final_url)
  files = {
    site.fixture_path => without_scripts(html),
    site.extractor_path => extractor_source(site),
    site.test_path => test_source(site)
  }
  existing = files.keys.select { |path| File.exist?(path) }
  abort "Already exists: #{existing.join(", ")}" if existing.any?

  registry = registered(site)
  files.each do |path, content|
    FileUtils.mkdir_p(File.dirname(path))
    File.write(path, content)
  end
  File.write(REGISTRY, registry)

  puts "Host: #{site.host}"
  puts "Redirected from #{url.host}" if url.host.downcase != site.host
  puts (files.keys + [REGISTRY]).map { |path| path.delete_prefix("#{ROOT}/") }
end

class Site
  attr_reader :url, :host

  def initialize(url)
    @url = url
    @host = url.host.downcase
  end

  def segments
    host.split(".").map do |part|
      part = part.tr("-", "_")
      part.match?(/\A\d/) || GITIGNORED.include?(part) ? "_#{part}" : part
    end
  end

  def package
    "#{PACKAGE}.#{segments.map { |part| KEYWORDS.include?(part) ? "`#{part}`" : part }.join(".")}"
  end

  def name
    host.split(/[.-]/).map(&:capitalize).join.sub(/\A(?=\d)/, "Site") + "Extractor"
  end

  def slug
    last = url.path.split("/").reject(&:empty?).last.to_s
    slug = last.sub(/\.\w+\z/, "").downcase.gsub(/[^a-z0-9]+/, "-").gsub(/\A-|-\z/, "")[0, 80]
    slug.empty? ? "article" : slug
  end

  def fixture = "#{host}/#{slug}.html"
  def fixture_path = File.join(FIXTURES, fixture)
  def extractor_path = File.join(MAIN, *segments, "#{name}.kt")
  def test_path = File.join(TEST, *segments, "#{name}Test.kt")
end

def parse_url(value)
  url = URI.parse(value.to_s)
  abort "Usage: ruby #{$PROGRAM_NAME} <article-url>" unless url.is_a?(URI::HTTP) && url.host
  url
rescue URI::InvalidURIError
  abort "Not a valid URL: #{value}"
end

# Extractors.get falls back to the last two labels of the host
def check_unregistered(host)
  host = host.downcase
  bare = Regexp.escape(host.delete_prefix("www."))
  base = Regexp.escape(host.split(".").last(2).join("."))
  pattern = /"(?:(?:www\.)?#{bare}|#{base})"/
  match = Dir.glob(File.join(MAIN, "**/*Extractor.kt")).find { |path| File.read(path).match?(pattern) }
  abort "#{host} is already covered by an extractor: #{match.delete_prefix("#{ROOT}/")}" if match
end

def fetch(url)
  (MAX_REDIRECTS + 1).times do
    response = Net::HTTP.start(url.host, url.port, use_ssl: url.scheme == "https", open_timeout: 15, read_timeout: 30) do |http|
      http.get(url.request_uri, HEADERS)
    end

    if response.is_a?(Net::HTTPRedirection)
      url = redirect_url(url, response["location"])
      next
    end

    abort "Could not download the page: HTTP #{response.code}" unless response.is_a?(Net::HTTPSuccess)
    abort "Not an HTML page: #{response["content-type"]}" unless response.content_type.to_s.include?("html")
    return [to_utf8(response), url]
  end
  abort "Could not download the page: too many redirects"
rescue IOError, SocketError, SystemCallError, Timeout::Error, OpenSSL::SSL::SSLError, Net::ProtocolError,
  Net::HTTPBadResponse, URI::Error, ArgumentError => e
  abort "Could not download the page: #{e.message}"
end

def redirect_url(url, location)
  encoded = location.to_s.b.gsub(/[^\x21-\x7E]/n) { |byte| format("%%%02X", byte.ord) }
  target = URI.join(url, encoded)
  abort "Could not download the page: redirected to #{location}" unless target.is_a?(URI::HTTP) && target.host
  target
end

def to_utf8(response)
  body = response.body.b
  charset = response.type_params["charset"] || body[0, 2048][/<meta[^>]+charset=["']?([\w-]+)/i, 1] || "UTF-8"
  body.force_encoding(charset).encode("UTF-8", invalid: :replace, undef: :replace).scrub
rescue ArgumentError, Encoding::ConverterNotFoundError
  body.force_encoding("UTF-8").scrub
end

# Scripts can carry API keys, and the parser drops them before an extractor runs.
def without_scripts(html)
  html.gsub(%r{<script\b.*?</script\s*>\s*}mi, "")
end

def registered(site)
  lines = File.readlines(REGISTRY)
  abort "#{site.name} is already registered" if lines.any? { |line| line.strip == "#{site.name}," }

  statement = "import #{site.package}.#{site.name}\n"
  imports = lines.each_index.select { |i| lines[i].start_with?("import #{PACKAGE}.") }
  after = imports.reverse.find { |i| lines[i] < statement } || imports.first - 1
  neighbor = lines[after][/\.(\w+)$/, 1]
  entry = lines.index { |line| line.strip == "#{neighbor}," } || lines.index { |line| line.include?("listOf(") }

  lines.insert(entry + 1, "            #{site.name},\n")
  lines.insert(after + 1, statement)
  lines.join
end

def extractor_source(site)
  <<~KOTLIN
    package #{site.package}

    import com.jocmp.mercury.extractors.extractor

    val #{site.name} =
        extractor("#{site.host}") {
        }
  KOTLIN
end

def test_source(site)
  <<~KOTLIN
    package #{site.package}

    import com.jocmp.mercury.Mercury
    import com.jocmp.mercury.ParseOptions
    import com.jocmp.mercury.ParseResult
    import com.jocmp.mercury.extractors.Extractors
    import com.jocmp.mercury.utils.text.excerptContent
    import kotlinx.coroutines.runBlocking
    import org.jsoup.Jsoup
    import java.time.Instant
    import kotlin.test.Test
    import kotlin.test.assertEquals

    class #{site.name}Test {
        @Test
        fun `is selected properly`() {
            assertEquals("#{site.host}", Extractors.get(URL)?.domain)
        }

        @Test
        fun `returns the title`() {
            assertEquals("TODO", result.title)
        }

        @Test
        fun `returns the author`() {
            assertEquals("TODO", result.author)
        }

        @Test
        fun `returns the date published`() {
            // TODO
            assertEquals(Instant.parse("1970-01-01T00:00:00Z"), result.datePublished)
        }

        @Test
        fun `returns the dek`() {
            assertEquals("TODO", result.dek)
        }

        @Test
        fun `returns the lead image url`() {
            assertEquals("TODO", result.leadImageUrl)
        }

        @Test
        fun `returns the content`() {
            assertEquals("TODO: first 13 words", excerptContent(content.text(), 13))
        }

        companion object {
            private const val URL = "#{site.url.to_s.gsub("$", "%24")}"

            private val result: ParseResult by lazy {
                val html = #{site.name}Test::class.java.getResource("/fixtures/#{site.fixture}")!!.readText()

                // Without the fallback, so the generic parser can't cover for a broken selector
                runBlocking { Mercury.parse(URL, ParseOptions(html = html, fallback = false)) }
            }

            private val content by lazy { Jsoup.parseBodyFragment(result.content.orEmpty()).body() }
        }
    }
  KOTLIN
end

main
