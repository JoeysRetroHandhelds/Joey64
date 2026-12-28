#pragma once
// The games the present thread helped, each at a Resolution: "<ROM hash> <resolution>" a line, the newest last. One that is
// in it starts with the thread (present_later_rule.h). Checked on a PC by devtools/present_later_rule_test.cpp.
#include <algorithm>
#include <cstdio>
#include <filesystem>
#include <string>
#include <system_error>
#include <utility>
#include <vector>

namespace presentlater {

class Memory {
public:
    static constexpr size_t kMost = 400;
    explicit Memory(std::string path) : path_(std::move(path)) {
        if (FILE* f = fopen(path_.c_str(), "rb")) {
            char line[96];
            while (fgets(line, sizeof line, f)) {
                std::string s(line);
                while (!s.empty() && (s.back() == '\n' || s.back() == '\r')) s.pop_back();
                if (!s.empty()) lines_.push_back(s);
            }
            fclose(f);
        }
    }
    bool has(const std::string& key) const { return std::find(lines_.begin(), lines_.end(), key) != lines_.end(); }
    // False: it couldn't be written; this play goes on with it either way.
    bool set(const std::string& key, bool helped) {
        if (has(key) == helped) return true;
        lines_.erase(std::remove(lines_.begin(), lines_.end(), key), lines_.end());
        if (helped) lines_.push_back(key);
        if (lines_.size() > kMost) lines_.erase(lines_.begin(), lines_.end() - kMost);
        const std::string part = path_ + ".part";
        FILE* f = fopen(part.c_str(), "wb");
        if (!f) return false;
        bool ok = true;
        for (const auto& l : lines_) ok = fprintf(f, "%s\n", l.c_str()) > 0 && ok;
        ok = fclose(f) == 0 && ok;
        std::error_code failed;
        if (ok) std::filesystem::rename(part, path_, failed); // over the old one
        return ok && !failed;
    }

private:
    std::string path_;
    std::vector<std::string> lines_;
};

} // namespace presentlater
