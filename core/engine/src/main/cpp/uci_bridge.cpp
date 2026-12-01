// JNI bridge: runs Stockfish's own UCI loop on a native thread and connects
// std::cin / std::cout to thread-safe line queues that Kotlin reads/writes.
// Stockfish sources are untouched (except main.cpp, which is replaced by this file).

#include <jni.h>

#include <condition_variable>
#include <deque>
#include <iostream>
#include <mutex>
#include <streambuf>
#include <string>
#include <thread>

#include "bitboard.h"
#include "misc.h"
#include "position.h"
#include "tune.h"
#include "uci.h"

namespace {

// Heap-allocated and never freed on purpose: the engine thread may still be blocked on these
// when the process exits, and running their destructors then would deadlock.
std::mutex&              inMutex  = *new std::mutex;
std::condition_variable& inCv     = *new std::condition_variable;
std::deque<std::string>& inQueue  = *new std::deque<std::string>;

std::mutex&              outMutex = *new std::mutex;
std::condition_variable& outCv    = *new std::condition_variable;
std::deque<std::string>& outQueue = *new std::deque<std::string>;

std::once_flag startFlag;

class QueueInBuf: public std::streambuf {
   protected:
    int_type underflow() override {
        if (gptr() < egptr())
            return traits_type::to_int_type(*gptr());
        std::unique_lock<std::mutex> lock(inMutex);
        inCv.wait(lock, [] { return !inQueue.empty(); });
        current = inQueue.front() + "\n";
        inQueue.pop_front();
        setg(current.data(), current.data(), current.data() + current.size());
        return traits_type::to_int_type(*gptr());
    }

   private:
    std::string current;
};

class QueueOutBuf: public std::streambuf {
   protected:
    int_type overflow(int_type c) override {
        if (c == traits_type::eof())
            return traits_type::not_eof(c);
        put(static_cast<char>(c));
        return c;
    }

    std::streamsize xsputn(const char* s, std::streamsize n) override {
        for (std::streamsize i = 0; i < n; ++i)
            put(s[i]);
        return n;
    }

   private:
    void put(char c) {
        if (c == '\n')
        {
            {
                std::lock_guard<std::mutex> lock(outMutex);
                outQueue.push_back(line);
                if (outQueue.size() > 20000)
                    outQueue.pop_front();
            }
            outCv.notify_all();
            line.clear();
        }
        else
            line.push_back(c);
    }
    std::string line;
};

QueueInBuf&  inBuf  = *new QueueInBuf;
QueueOutBuf& outBuf = *new QueueOutBuf;

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_chesscoachy_engine_NativeStockfish_nativeStart(JNIEnv* env, jobject, jstring jdir) {
    const char* raw = env->GetStringUTFChars(jdir, nullptr);
    std::string dir(raw);
    env->ReleaseStringUTFChars(jdir, raw);

    std::call_once(startFlag, [dir] {
        std::cin.rdbuf(&inBuf);
        std::cin.tie(nullptr);
        std::cout.rdbuf(&outBuf);
        std::thread([dir] {
            using namespace Stockfish;
            // argv[0] decides the "binary directory" Stockfish searches for the default nets.
            std::string argv0 = dir + "/stockfish";
            char*       argv[] = {argv0.data(), nullptr};
            std::cout << engine_info() << std::endl;
            Bitboards::init();
            Position::init();
            UCIEngine uci(1, argv);
            Tune::init(uci.engine_options());
            uci.loop();
        }).detach();
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_chesscoachy_engine_NativeStockfish_nativeSend(JNIEnv* env, jobject, jstring jcmd) {
    const char* raw = env->GetStringUTFChars(jcmd, nullptr);
    std::string cmd(raw);
    env->ReleaseStringUTFChars(jcmd, raw);
    if (cmd == "quit")
        return;  // never terminate the in-process engine
    {
        std::lock_guard<std::mutex> lock(inMutex);
        inQueue.push_back(cmd);
    }
    inCv.notify_one();
}

// Blocks up to timeoutMs for the next output line; returns null on timeout.
extern "C" JNIEXPORT jstring JNICALL
Java_com_chesscoachy_engine_NativeStockfish_nativeReadLine(JNIEnv* env, jobject, jint timeoutMs) {
    std::unique_lock<std::mutex> lock(outMutex);
    if (!outCv.wait_for(lock, std::chrono::milliseconds(timeoutMs),
                        [] { return !outQueue.empty(); }))
        return nullptr;
    std::string line = outQueue.front();
    outQueue.pop_front();
    lock.unlock();
    return env->NewStringUTF(line.c_str());
}
